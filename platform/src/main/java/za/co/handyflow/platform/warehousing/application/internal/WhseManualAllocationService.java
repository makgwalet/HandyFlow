package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Choosing stock for one order line by hand (the plan's manual allocation). Off the normal path: orders still allocate first-expiry-first-out
 * when picking starts. A person with the right can, while the order is being picked and before any picking has started on it, replace one
 * line's allocation with positions they choose. The old allocation of that line is given back and the new one made through
 * {@link WhseInventoryService}, the single place stock allocation changes; the order's open pick tasks are cancelled and rebuilt so they
 * match. The choice and the reason are audited. Stock automatic allocation would refuse is refused here too.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseManualAllocationService {

    private static final String REF_TYPE = "OUTBOUND_ORDER";

    private final JdbcTemplate jdbc;
    private final WhseInventoryService inventoryService;
    private final WhseTaskService taskService;

    @org.springframework.beans.factory.annotation.Value("${handyflow.warehousing.billing-zone:Africa/Johannesburg}")
    private String zoneId = "Africa/Johannesburg";

    /** One candidate position for the line, and whether (and why not) it can be chosen. */
    public record OptionRow(UUID inventoryId, UUID lotId, String lotNumber, LocalDate expiryDate, boolean lotBlocked, UUID locationId,
                            String locationCode, String status, BigDecimal availableForLine, BigDecimal heldByLine, String blockedBecause) {}
    public record Options(UUID lineId, BigDecimal required, boolean canChange, String cannotChangeBecause, List<OptionRow> options) {}

    /** A chosen position and quantity, as the endpoint receives them. */
    public record PieceInput(UUID inventoryId, BigDecimal qty) {}

    private record Line(UUID id, UUID clientId, UUID itemId, BigDecimal required, BigDecimal qtyPicked, String orderStatus, String orderRef, boolean serial,
                        Integer minShelfLife) {}

    @Transactional(readOnly = true)
    public Options options(TenantId tenantId, UUID orderId, UUID lineId) {
        Line line = line(tenantId, orderId, lineId);
        String why = cannotChange(tenantId, orderId, line);
        LocalDate today = LocalDate.now(ZoneId.of(zoneId));
        List<OptionRow> rows = new ArrayList<>();
        Map<UUID, BigDecimal> held = held(tenantId, lineId);
        for (WhseManualAllocationRules.Option o : candidates(tenantId, line, held).values()) {
            rows.add(new OptionRow(o.inventoryId(), o.lotId(), o.lotNumber(), o.expiry(), o.lotBlocked(), o.locationId(), o.locationCode(), o.status(),
                    o.availableForLine(), held.getOrDefault(o.inventoryId(), BigDecimal.ZERO),
                    WhseManualAllocationRules.ineligible(o, today, line.minShelfLife())));
        }
        return new Options(lineId, line.required(), why == null, why, rows);
    }

    @Transactional
    public void allocate(TenantId tenantId, UUID orderId, UUID lineId, List<PieceInput> input, String reason, UUID actor) {
        List<WhseManualAllocationRules.Piece> pieces = input == null ? List.of() : input.stream().map(p -> new WhseManualAllocationRules.Piece(p.inventoryId(), p.qty())).toList();
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        WhseManualAllocationRules.checkReason(reason);
        Line line = line(tenantId, orderId, lineId);
        String why = cannotChange(tenantId, orderId, line);
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "MANUAL_NOT_ALLOWED");
        Map<UUID, BigDecimal> held = held(tenantId, lineId);
        Map<UUID, WhseManualAllocationRules.Option> options = candidates(tenantId, line, held);
        WhseManualAllocationRules.check(pieces, line.required(), options, LocalDate.now(ZoneId.of(zoneId)), line.minShelfLife());

        UUID t = tenantId.getValue();
        // 1. give back what the line holds now (rows when it has them, otherwise the single location it was allocated from)
        List<Object[]> rows = jdbc.query("SELECT id, inventory_id, qty FROM whse_order_lot_allocations WHERE tenant_id = ? AND order_line_id = ? AND status = 'ALLOCATED' ORDER BY created_at, id",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3)}, t, lineId);
        List<String> before = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (Object[] r : rows) {
                inventoryService.deallocateById(tenantId, (UUID) r[1], (BigDecimal) r[2], REF_TYPE, orderId, line.orderRef(), actor);
                jdbc.update("UPDATE whse_order_lot_allocations SET status = 'RELEASED', closed_at = now() WHERE tenant_id = ? AND id = ?", t, (UUID) r[0]);
                before.add("{\"inventoryId\":\"" + r[1] + "\",\"qty\":" + ((BigDecimal) r[2]).toPlainString() + "}");
            }
        } else {
            UUID loc = jdbc.queryForObject("SELECT location_id FROM whse_outbound_order_lines WHERE tenant_id = ? AND id = ?", UUID.class, t, lineId);
            inventoryService.deallocateStock(tenantId, line.clientId(), line.itemId(), loc, line.required(), REF_TYPE, orderId, line.orderRef(), actor);
            before.add("{\"locationId\":\"" + loc + "\",\"qty\":" + line.required().toPlainString() + "}");
        }
        // 2. make the chosen allocation
        List<String> after = new ArrayList<>();
        UUID firstLocation = null;
        for (WhseManualAllocationRules.Piece p : pieces) {
            WhseManualAllocationRules.Option o = options.get(p.inventoryId());
            inventoryService.allocateById(tenantId, p.inventoryId(), p.qty(), REF_TYPE, orderId, line.orderRef(), actor);
            jdbc.update("INSERT INTO whse_order_lot_allocations (id, tenant_id, order_id, order_line_id, inventory_id, lot_id, location_id, qty) VALUES (?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t, orderId, lineId, p.inventoryId(), o.lotId(), o.locationId(), p.qty());
            if (firstLocation == null) firstLocation = o.locationId();
            after.add("{\"inventoryId\":\"" + p.inventoryId() + "\",\"qty\":" + p.qty().toPlainString() + "}");
        }
        jdbc.update("UPDATE whse_outbound_order_lines SET location_id = ? WHERE tenant_id = ? AND id = ?", firstLocation, t, lineId);
        // 3. the pick tasks are built from the allocations, so rebuild them (none has been started: checked above)
        taskService.cancelPickTasks(tenantId, orderId, "Stock chosen by hand for a line");
        taskService.createPickTasks(tenantId, orderId);
        audit(tenantId, actor, lineId, "{\"orderId\":\"" + orderId + "\",\"reason\":" + json(reason.trim()) + ",\"before\":[" + String.join(",", before) + "],\"after\":[" + String.join(",", after) + "]}");
    }

    /** Null when the line's allocation may be changed now, otherwise the plain reason it may not. */
    private String cannotChange(TenantId tenantId, UUID orderId, Line line) {
        if (!"PICKING".equals(line.orderStatus())) return "Stock can be chosen by hand only while the order is being picked (this one is " + line.orderStatus() + ").";
        if (line.serial()) return "This item is serial tracked; its allocation cannot be chosen by hand.";
        if (line.required().signum() <= 0) return "Nothing is left to ship on this line.";
        if (line.qtyPicked().signum() > 0) return "Picking has started on this line.";
        Integer started = jdbc.queryForObject("SELECT count(*) FROM whse_tasks WHERE tenant_id = ? AND task_type = 'PICK' AND reference_id = ? AND status IN ('IN_PROGRESS','DONE','SHORT')",
                Integer.class, tenantId.getValue(), orderId);
        if (started != null && started > 0) return "Picking has started on this order. Finish it, or re-allocate or cancel the order.";
        return null;
    }

    private Line line(TenantId tenantId, UUID orderId, UUID lineId) {
        List<Line> l = jdbc.query("""
                SELECT ol.id, o.client_id, ol.item_id, ol.qty_ordered - ol.qty_short, ol.qty_picked, o.status, o.order_reference, coalesce(i.serial_tracked, false), i.min_shelf_life_days
                  FROM whse_outbound_order_lines ol JOIN whse_outbound_orders o ON o.id = ol.order_id AND o.tenant_id = ol.tenant_id
                  JOIN whse_items i ON i.id = ol.item_id AND i.tenant_id = ol.tenant_id
                 WHERE ol.tenant_id = ? AND ol.order_id = ? AND ol.id = ?""",
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getBigDecimal(5),
                        rs.getString(6), rs.getString(7), rs.getBoolean(8), (Integer) rs.getObject(9)),
                tenantId.getValue(), orderId, lineId);
        if (l.isEmpty()) throw new ResourceNotFoundException("WhseOutboundOrderLine", lineId.toString());
        return l.get(0);
    }

    /** What the line holds now, per position (rows it has; empty for a legacy single-location line). */
    private Map<UUID, BigDecimal> held(TenantId tenantId, UUID lineId) {
        Map<UUID, BigDecimal> m = new LinkedHashMap<>();
        jdbc.query("SELECT inventory_id, sum(qty) FROM whse_order_lot_allocations WHERE tenant_id = ? AND order_line_id = ? AND status = 'ALLOCATED' GROUP BY inventory_id",
                rs -> { m.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, tenantId.getValue(), lineId);
        return m;
    }

    /** Every position of the line's item for its client, in first-expiry-first-out order. What the line holds counts as free to it. */
    private Map<UUID, WhseManualAllocationRules.Option> candidates(TenantId tenantId, Line line, Map<UUID, BigDecimal> held) {
        Map<UUID, WhseManualAllocationRules.Option> out = new LinkedHashMap<>();
        jdbc.query("""
                SELECT i.id, i.lot_id, l.lot_number, l.expiry_date, coalesce(l.blocked, false), i.location_id, loc.code, i.status, i.qty_on_hand - i.qty_allocated
                  FROM whse_inventory i JOIN whse_locations loc ON loc.id = i.location_id LEFT JOIN whse_lots l ON l.id = i.lot_id
                 WHERE i.tenant_id = ? AND i.client_id = ? AND i.item_id = ? AND loc.deleted_at IS NULL
                   AND (i.qty_on_hand - i.qty_allocated > 0 OR i.qty_allocated > 0)
                 ORDER BY l.expiry_date NULLS LAST, l.lot_number NULLS LAST, loc.code, i.id""", rs -> {
            UUID inv = rs.getObject(1, UUID.class);
            BigDecimal free = rs.getBigDecimal(9).add(held.getOrDefault(inv, BigDecimal.ZERO));
            out.put(inv, new WhseManualAllocationRules.Option(inv, rs.getObject(2, UUID.class), rs.getString(3),
                    rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate(), rs.getBoolean(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8), free));
        }, tenantId.getValue(), line.clientId(), line.itemId());
        return out;
    }

    private void audit(TenantId tenantId, UUID actor, UUID lineId, String afterJson) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?, ?::jsonb)",
                tenantId.getValue(), actor, name, "WHSE_MANUAL_ALLOCATION", "WHSE_ORDER_LINE", lineId, afterJson);
        log.info("[Warehousing] WHSE_MANUAL_ALLOCATION tenant={} by={} line={}", tenantId.getValue(), actor, lineId);
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ") + "\"";
    }
}
