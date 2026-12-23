package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Transfer orders between two warehouses, with the stock in transit in between. The ledger stays append-only: dispatching writes one TRANSFER row
 * out per line, receiving or sending back writes one TRANSFER row in. Nothing is written off here. Every step is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseTransferService {

    private static final String SEQUENCE = "WAREHOUSING_TRANSFER";
    private static final String REFERENCE_TYPE = "TRANSFER_ORDER";

    private final JdbcTemplate jdbc;
    private final WhseInventoryService inventory;
    private final TenantSequenceService sequences;

    public record NewLine(UUID itemId, UUID lotId, UUID fromLocationId, BigDecimal qty) {}
    public record LineView(UUID id, UUID itemId, String sku, String itemDescription, UUID lotId, String lotNumber, UUID fromLocationId, String fromLocationCode,
                           BigDecimal qtyPlanned, BigDecimal qtySent, BigDecimal qtyReceived, BigDecimal qtyReturned, BigDecimal qtyOnTheWay) {}
    public record Summary(UUID id, String number, String status, UUID clientId, String clientName, UUID fromWarehouseId, String fromWarehouse,
                          UUID toWarehouseId, String toWarehouse, int lines, Instant createdAt, Instant dispatchedAt, Instant completedAt) {}
    public record Detail(Summary summary, String notes, List<LineView> lines) {}
    public record OnTheWay(String number, UUID transferId, String sku, String itemDescription, String lotNumber, String fromWarehouse, String toWarehouse,
                           BigDecimal qty, Instant dispatchedAt) {}

    private void needActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private void audit(UUID tenant, UUID actor, String action, UUID transferId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_TRANSFER_ORDER', ?, ?::jsonb)",
                tenant, actor, name, action, transferId, json);
    }

    // ── Create ────────────────────────────────────────────────────────────

    @Transactional
    public Detail create(TenantId tenantId, UUID clientId, UUID fromWarehouseId, UUID toWarehouseId, String notes, List<NewLine> newLines, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseTransferRules.checkHeader(fromWarehouseId, toWarehouseId);
        List<WhseTransferRules.Line> lines = newLines == null ? List.of()
                : newLines.stream().map(l -> new WhseTransferRules.Line(l.itemId(), l.lotId(), l.fromLocationId(), l.qty())).toList();
        WhseTransferRules.checkLines(lines);
        if (notes != null && notes.length() > 1000) throw new IllegalArgumentException("The notes can be at most 1000 characters.");
        requireActiveWarehouse(t, fromWarehouseId, "The warehouse the stock leaves");
        requireActiveWarehouse(t, toWarehouseId, "The warehouse the stock goes to");
        Integer client = jdbc.queryForObject("SELECT count(*) FROM whse_clients WHERE id = ? AND tenant_id = ?", Integer.class, clientId, t);
        if (client == null || client == 0) throw new ResourceNotFoundException("Client", String.valueOf(clientId));
        for (NewLine l : newLines) checkLine(t, clientId, fromWarehouseId, l);
        UUID id = UUID.randomUUID();
        String number = WhseTransferRules.numberFor(sequences.nextValue(tenantId, SEQUENCE));
        jdbc.update("INSERT INTO whse_transfer_orders (id, tenant_id, number, client_id, from_warehouse_id, to_warehouse_id, status, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)",
                id, t, number, clientId, fromWarehouseId, toWarehouseId, notes == null || notes.isBlank() ? null : notes.strip(), actor);
        for (NewLine l : newLines) {
            jdbc.update("INSERT INTO whse_transfer_lines (id, tenant_id, transfer_id, item_id, lot_id, from_location_id, qty_planned) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t, id, l.itemId(), l.lotId(), l.fromLocationId(), l.qty());
        }
        audit(t, actor, "WHSE_TRANSFER_CREATED", id, "{\"number\":\"" + number + "\",\"lines\":" + newLines.size() + "}");
        log.info("[Warehousing] WHSE_TRANSFER_CREATED tenant={} by={} transfer={}", t, actor, number);
        return get(tenantId, id);
    }

    private void requireActiveWarehouse(UUID t, UUID warehouseId, String what) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_warehouses WHERE id = ? AND tenant_id = ? AND active AND deleted_at IS NULL", Integer.class, warehouseId, t);
        if (n == null || n == 0) throw new IllegalArgumentException(what + " was not found or is not active.");
    }

    /** The item belongs to the client and is not serial-tracked; the lot belongs to the item; the location is an active one in the source warehouse. */
    private void checkLine(UUID t, UUID clientId, UUID fromWarehouseId, NewLine l) {
        List<Object[]> item = jdbc.query("SELECT sku, lot_tracked, serial_tracked FROM whse_items WHERE id = ? AND tenant_id = ? AND client_id = ? AND active AND deleted_at IS NULL",
                (rs, i) -> new Object[]{rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)}, l.itemId(), t, clientId);
        if (item.isEmpty()) throw new IllegalArgumentException("An item on the list was not found for this client, or is not active.");
        String sku = (String) item.get(0)[0];
        WhseTransferRules.checkItem(sku, (Boolean) item.get(0)[1], (Boolean) item.get(0)[2], l.lotId());
        if (l.lotId() != null) {
            Integer lot = jdbc.queryForObject("SELECT count(*) FROM whse_lots WHERE id = ? AND tenant_id = ? AND client_id = ? AND item_id = ?", Integer.class, l.lotId(), t, clientId, l.itemId());
            if (lot == null || lot == 0) throw new IllegalArgumentException("The lot chosen for " + sku + " was not found.");
        }
        requireLocation(t, l.fromLocationId(), fromWarehouseId, "The location to take " + sku + " from");
    }

    private void requireLocation(UUID t, UUID locationId, UUID warehouseId, String what) {
        if (locationId == null) throw new IllegalArgumentException("Choose a location.");
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_locations WHERE id = ? AND tenant_id = ? AND warehouse_id = ? AND active AND deleted_at IS NULL",
                Integer.class, locationId, t, warehouseId);
        if (n == null || n == 0) throw new IllegalArgumentException(what + " must be an active location in the right warehouse.");
    }

    // ── Dispatch, receive, send back, cancel ──────────────────────────────

    private record Header(UUID id, String number, String status, UUID clientId, UUID fromWarehouseId, UUID toWarehouseId) {}

    private Header lock(UUID t, UUID id) {
        List<Header> r = jdbc.query("SELECT id, number, status, client_id, from_warehouse_id, to_warehouse_id FROM whse_transfer_orders WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Header(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class)), id, t);
        if (r.isEmpty()) throw new ResourceNotFoundException("Transfer order", id.toString());
        return r.get(0);
    }

    private record LineRow(UUID id, UUID itemId, UUID lotId, UUID fromLocationId, BigDecimal planned, BigDecimal sent, BigDecimal received, BigDecimal returned) {}

    private List<LineRow> lineRows(UUID t, UUID transferId) {
        return jdbc.query("SELECT id, item_id, lot_id, from_location_id, qty_planned, qty_sent, qty_received, qty_returned FROM whse_transfer_lines WHERE transfer_id = ? AND tenant_id = ? ORDER BY id",
                (rs, i) -> new LineRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8)), transferId, t);
    }

    @Transactional
    public Detail dispatch(TenantId tenantId, UUID id, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        Header h = lock(t, id);
        WhseTransferRules.checkDispatch(h.status());
        requireActiveWarehouse(t, h.fromWarehouseId(), "The warehouse the stock leaves");
        requireActiveWarehouse(t, h.toWarehouseId(), "The warehouse the stock goes to");
        for (LineRow l : lineRows(t, id)) {
            // The source location may have been changed or closed since the draft was made.
            requireLocation(t, l.fromLocationId(), h.fromWarehouseId(), "The location to send from");
            inventory.removeForTransfer(tenantId, h.clientId(), l.itemId(), l.fromLocationId(), l.lotId(), l.planned(), REFERENCE_TYPE, id, h.number(),
                    "Sent on transfer " + h.number(), actor, "TRF:" + l.id() + ":OUT");
            jdbc.update("UPDATE whse_transfer_lines SET qty_sent = qty_planned WHERE id = ? AND tenant_id = ?", l.id(), t);
        }
        jdbc.update("UPDATE whse_transfer_orders SET status = 'IN_TRANSIT', dispatched_by = ?, dispatched_at = now() WHERE id = ? AND tenant_id = ?", actor, id, t);
        audit(t, actor, "WHSE_TRANSFER_DISPATCHED", id, "{\"number\":\"" + h.number() + "\"}");
        log.info("[Warehousing] WHSE_TRANSFER_DISPATCHED tenant={} by={} transfer={}", t, actor, h.number());
        return get(tenantId, id);
    }

    /** Stock arrives at a location of the destination warehouse. */
    @Transactional
    public Detail receive(TenantId tenantId, UUID id, UUID lineId, BigDecimal qty, UUID toLocationId, UUID actor) {
        return arrive(tenantId, id, lineId, qty, toLocationId, actor, true);
    }

    /** The missing remainder is put back at a location of the source warehouse. */
    @Transactional
    public Detail sendBack(TenantId tenantId, UUID id, UUID lineId, BigDecimal qty, UUID toLocationId, UUID actor) {
        return arrive(tenantId, id, lineId, qty, toLocationId, actor, false);
    }

    private Detail arrive(TenantId tenantId, UUID id, UUID lineId, BigDecimal qty, UUID locationId, UUID actor, boolean receive) {
        needActor(actor);
        UUID t = tenantId.getValue();
        Header h = lock(t, id);
        LineRow line = lineRows(t, id).stream().filter(l -> l.id().equals(lineId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Transfer line", String.valueOf(lineId)));
        BigDecimal remaining = WhseTransferRules.remaining(line.sent(), line.received(), line.returned());
        WhseTransferRules.checkMove(h.status(), qty, remaining);
        requireLocation(t, locationId, receive ? h.toWarehouseId() : h.fromWarehouseId(),
                receive ? "The location to receive at" : "The location to put the stock back at");
        inventory.addFromTransfer(tenantId, h.clientId(), line.itemId(), locationId, line.lotId(), qty, REFERENCE_TYPE, id, h.number(),
                (receive ? "Received on transfer " : "Sent back on transfer ") + h.number(), actor, null);
        jdbc.update(receive ? "UPDATE whse_transfer_lines SET qty_received = qty_received + ? WHERE id = ? AND tenant_id = ?"
                            : "UPDATE whse_transfer_lines SET qty_returned = qty_returned + ? WHERE id = ? AND tenant_id = ?", qty, lineId, t);
        audit(t, actor, receive ? "WHSE_TRANSFER_RECEIVED" : "WHSE_TRANSFER_SENT_BACK", id,
                "{\"number\":\"" + h.number() + "\",\"line\":\"" + lineId + "\",\"qty\":" + qty.stripTrailingZeros().toPlainString() + "}");
        List<BigDecimal> left = new ArrayList<>();
        for (LineRow l : lineRows(t, id)) left.add(WhseTransferRules.remaining(l.sent(), l.received(), l.returned()));
        if (WhseTransferRules.complete(left)) {
            jdbc.update("UPDATE whse_transfer_orders SET status = 'RECEIVED', completed_at = now() WHERE id = ? AND tenant_id = ?", id, t);
            audit(t, actor, "WHSE_TRANSFER_COMPLETED", id, "{\"number\":\"" + h.number() + "\"}");
        }
        log.info("[Warehousing] transfer {} line {} {} qty={} tenant={} by={}", h.number(), lineId, receive ? "received" : "sent back", qty, t, actor);
        return get(tenantId, id);
    }

    @Transactional
    public Detail cancel(TenantId tenantId, UUID id, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        Header h = lock(t, id);
        WhseTransferRules.checkCancel(h.status());
        jdbc.update("UPDATE whse_transfer_orders SET status = 'CANCELLED', cancelled_at = now() WHERE id = ? AND tenant_id = ?", id, t);
        audit(t, actor, "WHSE_TRANSFER_CANCELLED", id, "{\"number\":\"" + h.number() + "\"}");
        return get(tenantId, id);
    }

    // ── Reading ───────────────────────────────────────────────────────────

    private static final String SUMMARY_SQL = """
            SELECT o.id, o.number, o.status, o.client_id, c.trading_name, o.from_warehouse_id, fw.name, o.to_warehouse_id, tw.name,
                   (SELECT count(*) FROM whse_transfer_lines l WHERE l.transfer_id = o.id AND l.tenant_id = o.tenant_id),
                   o.created_at, o.dispatched_at, o.completed_at
              FROM whse_transfer_orders o
              JOIN whse_clients c ON c.id = o.client_id
              JOIN whse_warehouses fw ON fw.id = o.from_warehouse_id AND fw.tenant_id = o.tenant_id
              JOIN whse_warehouses tw ON tw.id = o.to_warehouse_id AND tw.tenant_id = o.tenant_id
             WHERE o.tenant_id = ?""";

    private static Summary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Summary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                rs.getObject(6, UUID.class), rs.getString(7), rs.getObject(8, UUID.class), rs.getString(9), rs.getInt(10),
                rs.getTimestamp(11).toInstant(), rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(),
                rs.getTimestamp(13) == null ? null : rs.getTimestamp(13).toInstant());
    }

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId tenantId, String status) {
        String filter = status == null || status.isBlank() ? "" : " AND o.status = ?";
        Object[] args = filter.isEmpty() ? new Object[]{tenantId.getValue()} : new Object[]{tenantId.getValue(), status.trim().toUpperCase(java.util.Locale.ROOT)};
        return jdbc.query(SUMMARY_SQL + filter + " ORDER BY o.created_at DESC LIMIT 200", (rs, i) -> summary(rs), args);
    }

    @Transactional(readOnly = true)
    public Detail get(TenantId tenantId, UUID id) {
        UUID t = tenantId.getValue();
        List<Summary> s = jdbc.query(SUMMARY_SQL + " AND o.id = ?", (rs, i) -> summary(rs), t, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Transfer order", id.toString());
        String notes = jdbc.query("SELECT notes FROM whse_transfer_orders WHERE id = ? AND tenant_id = ?", rs -> rs.next() ? rs.getString(1) : null, id, t);
        List<LineView> lines = jdbc.query("""
                SELECT l.id, l.item_id, i.sku, i.description, l.lot_id, lt.lot_number, l.from_location_id, loc.code,
                       l.qty_planned, l.qty_sent, l.qty_received, l.qty_returned
                  FROM whse_transfer_lines l
                  JOIN whse_items i ON i.id = l.item_id
                  LEFT JOIN whse_lots lt ON lt.id = l.lot_id
                  JOIN whse_locations loc ON loc.id = l.from_location_id
                 WHERE l.transfer_id = ? AND l.tenant_id = ? ORDER BY i.sku, l.id""",
                (rs, i) -> new LineView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class),
                        rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11),
                        rs.getBigDecimal(12), WhseTransferRules.remaining(rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12))), id, t);
        return new Detail(s.get(0), notes, lines);
    }

    /** Stock that has left one warehouse and has not yet arrived anywhere: what is on the way, line by line. */
    @Transactional(readOnly = true)
    public List<OnTheWay> inTransit(TenantId tenantId) {
        return jdbc.query("""
                SELECT o.number, o.id, i.sku, i.description, lt.lot_number, fw.name, tw.name, l.qty_sent - l.qty_received - l.qty_returned, o.dispatched_at
                  FROM whse_transfer_orders o
                  JOIN whse_transfer_lines l ON l.transfer_id = o.id AND l.tenant_id = o.tenant_id
                  JOIN whse_items i ON i.id = l.item_id
                  LEFT JOIN whse_lots lt ON lt.id = l.lot_id
                  JOIN whse_warehouses fw ON fw.id = o.from_warehouse_id AND fw.tenant_id = o.tenant_id
                  JOIN whse_warehouses tw ON tw.id = o.to_warehouse_id AND tw.tenant_id = o.tenant_id
                 WHERE o.tenant_id = ? AND o.status = 'IN_TRANSIT' AND l.qty_sent - l.qty_received - l.qty_returned > 0
                 ORDER BY o.dispatched_at, o.number, i.sku LIMIT 1000""",
                (rs, n) -> new OnTheWay(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getBigDecimal(8), rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant()), tenantId.getValue());
    }
}
