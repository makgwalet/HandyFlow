package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.domain.model.WhseInventory;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What is recorded on a pallet licence plate. Recording stock on a plate changes no quantity. Only {@link #move} moves stock, and only when someone chooses
 * "move plate": every line goes to the new location in one step, or nothing does.
 * The quantities on plates for one stock line may not add up to more than is on hand at the moment they are set.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhsePlateStockService {

    private final JdbcTemplate jdbc;
    private final WhseInventoryService inventoryService;

    public record Line(UUID inventoryId, UUID itemId, String sku, String description, UUID locationId, String locationCode, String status,
                       BigDecimal qtyOnPlate, BigDecimal onHand, BigDecimal onAllPlates, boolean shortOnHand) {}
    public record Contents(UUID plateId, String plateNumber, String plateStatus, UUID warehouseId, String warehouseCode, UUID locationId, String locationCode, List<Line> lines) {}

    private void audit(UUID tenant, UUID actor, String action, UUID plateId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_LICENCE_PLATE', ?, ?::jsonb)",
                tenant, actor, name, action, plateId, json);
    }

    @Transactional(readOnly = true)
    public Contents contents(TenantId tenantId, UUID plateId) {
        return load(tenantId.getValue(), plateId);
    }

    /** Finds a plate from its printed number (a scan). */
    @Transactional(readOnly = true)
    public Contents byNumber(TenantId tenantId, String plateNumber) {
        String n = plateNumber == null ? "" : plateNumber.strip().toUpperCase(java.util.Locale.ROOT);
        if (n.isEmpty() || n.length() > 20) throw new IllegalArgumentException("Give the plate number.");
        List<UUID> ids = jdbc.query("SELECT id FROM whse_license_plates WHERE tenant_id = ? AND plate_number = ?", (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), n);
        if (ids.isEmpty()) throw new ResourceNotFoundException("Licence plate", n);
        return load(tenantId.getValue(), ids.get(0));
    }

    private Contents load(UUID t, UUID plateId) {
        List<Object[]> head = jdbc.query("""
                SELECT p.id, p.plate_number, p.status, p.warehouse_id, w.code FROM whse_license_plates p
                  JOIN whse_warehouses w ON w.id = p.warehouse_id AND w.tenant_id = p.tenant_id WHERE p.id = ? AND p.tenant_id = ?""",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)}, plateId, t);
        if (head.isEmpty()) throw new ResourceNotFoundException("Licence plate", String.valueOf(plateId));
        List<Line> lines = jdbc.query("""
                SELECT i.id, i.item_id, it.sku, it.description, i.location_id, l.code, i.status, pl.qty, i.qty_on_hand,
                       (SELECT COALESCE(SUM(x.qty), 0) FROM whse_plate_lines x WHERE x.inventory_id = i.id AND x.tenant_id = i.tenant_id)
                  FROM whse_plate_lines pl
                  JOIN whse_inventory i ON i.id = pl.inventory_id AND i.tenant_id = pl.tenant_id
                  JOIN whse_items it ON it.id = i.item_id
                  JOIN whse_locations l ON l.id = i.location_id
                 WHERE pl.plate_id = ? AND pl.tenant_id = ? ORDER BY it.sku, i.id""",
                (rs, n) -> {
                    BigDecimal onHand = rs.getBigDecimal(9), all = rs.getBigDecimal(10);
                    return new Line(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class),
                            rs.getString(6), rs.getString(7), rs.getBigDecimal(8), onHand, all, WhsePlateRules.isShort(onHand, all));
                }, plateId, t);
        Object[] h = head.get(0);
        UUID loc = lines.isEmpty() ? null : lines.get(0).locationId();
        String locCode = lines.isEmpty() ? null : lines.get(0).locationCode();
        return new Contents((UUID) h[0], (String) h[1], (String) h[2], (UUID) h[3], (String) h[4], loc, locCode, lines);
    }

    /** Sets how much of a stock line is on the plate (adds the line, or changes its quantity). */
    @Transactional
    public Contents setLine(TenantId tenantId, UUID plateId, UUID inventoryId, BigDecimal qty, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        WhsePlateRules.checkQty(qty);
        List<Object[]> plate = jdbc.query("SELECT status, warehouse_id FROM whse_license_plates WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class)}, plateId, t);
        if (plate.isEmpty()) throw new ResourceNotFoundException("Licence plate", plateId.toString());
        if (!"ISSUED".equals(plate.get(0)[0])) throw new IllegalStateException("This plate has been voided.");
        List<Object[]> inv = jdbc.query("""
                SELECT i.location_id, l.warehouse_id, i.qty_on_hand FROM whse_inventory i JOIN whse_locations l ON l.id = i.location_id AND l.tenant_id = i.tenant_id
                 WHERE i.id = ? AND i.tenant_id = ? FOR UPDATE OF i""",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3)}, inventoryId, t);
        if (inv.isEmpty()) throw new ResourceNotFoundException("Stock line", inventoryId.toString());
        WhsePlateRules.checkWarehouse((UUID) plate.get(0)[1], (UUID) inv.get(0)[1]);
        List<UUID> others = jdbc.query("""
                SELECT i.location_id FROM whse_plate_lines pl JOIN whse_inventory i ON i.id = pl.inventory_id AND i.tenant_id = pl.tenant_id
                 WHERE pl.plate_id = ? AND pl.tenant_id = ? AND pl.inventory_id <> ? LIMIT 1""", (rs, n) -> rs.getObject(1, UUID.class), plateId, t, inventoryId);
        WhsePlateRules.checkSameLocation(others.isEmpty() ? null : others.get(0), (UUID) inv.get(0)[0]);
        BigDecimal onOther = jdbc.queryForObject("SELECT COALESCE(SUM(qty), 0) FROM whse_plate_lines WHERE inventory_id = ? AND tenant_id = ? AND plate_id <> ?",
                BigDecimal.class, inventoryId, t, plateId);
        WhsePlateRules.checkFits(qty, (BigDecimal) inv.get(0)[2], onOther);
        int changed = jdbc.update("UPDATE whse_plate_lines SET qty = ?, updated_at = now() WHERE plate_id = ? AND inventory_id = ? AND tenant_id = ?", qty, plateId, inventoryId, t);
        if (changed == 0) jdbc.update("INSERT INTO whse_plate_lines (id, tenant_id, plate_id, inventory_id, qty, added_by) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), t, plateId, inventoryId, qty, actor);
        audit(t, actor, "WHSE_PLATE_STOCK_SET", plateId, "{\"inventoryId\":\"" + inventoryId + "\",\"qty\":" + qty.stripTrailingZeros().toPlainString() + "}");
        log.info("[Warehousing] WHSE_PLATE_STOCK_SET tenant={} by={} plate={} inventory={}", t, actor, plateId, inventoryId);
        return load(t, plateId);
    }

    @Transactional
    public Contents removeLine(TenantId tenantId, UUID plateId, UUID inventoryId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        List<String> st = jdbc.query("SELECT status FROM whse_license_plates WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), plateId, t);
        if (st.isEmpty()) throw new ResourceNotFoundException("Licence plate", plateId.toString());
        int n = jdbc.update("DELETE FROM whse_plate_lines WHERE plate_id = ? AND inventory_id = ? AND tenant_id = ?", plateId, inventoryId, t);
        if (n == 0) throw new ResourceNotFoundException("Stock on this plate", inventoryId.toString());
        audit(t, actor, "WHSE_PLATE_STOCK_REMOVED", plateId, "{\"inventoryId\":\"" + inventoryId + "\"}");
        log.info("[Warehousing] WHSE_PLATE_STOCK_REMOVED tenant={} by={} plate={} inventory={}", t, actor, plateId, inventoryId);
        return load(t, plateId);
    }


    /**
     * Moves a plate and all the stock recorded on it to another location of its warehouse. Each line is a TRANSFER (one row out, one in) through the
     * normal stock ledger, and the plate line follows the stock to its new position. If any line cannot move (not enough free stock, location full,
     * another client's stock there) nothing moves.
     */
    @Transactional
    public Contents move(TenantId tenantId, UUID plateId, UUID toLocationId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        List<Object[]> plate = jdbc.query("SELECT status, warehouse_id, plate_number FROM whse_license_plates WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3)}, plateId, t);
        if (plate.isEmpty()) throw new ResourceNotFoundException("Licence plate", plateId.toString());
        String plateNumber = (String) plate.get(0)[2];
        if (toLocationId == null) throw new IllegalArgumentException("Choose where the plate is going.");
        List<UUID> destWh = jdbc.query("SELECT warehouse_id FROM whse_locations WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> rs.getObject(1, UUID.class), toLocationId, t);
        if (destWh.isEmpty()) throw new ResourceNotFoundException("Location", toLocationId.toString());
        record Row(UUID inventoryId, BigDecimal qty, UUID clientId, UUID itemId, UUID locationId, UUID lotId, String status, BigDecimal onHand, BigDecimal allocated, String sku) {}
        List<Row> rows = jdbc.query("""
                SELECT pl.inventory_id, pl.qty, i.client_id, i.item_id, i.location_id, i.lot_id, i.status, i.qty_on_hand, i.qty_allocated, it.sku
                  FROM whse_plate_lines pl
                  JOIN whse_inventory i ON i.id = pl.inventory_id AND i.tenant_id = pl.tenant_id
                  JOIN whse_items it ON it.id = i.item_id
                 WHERE pl.plate_id = ? AND pl.tenant_id = ? ORDER BY i.id FOR UPDATE OF i""",
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class),
                        rs.getObject(6, UUID.class), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getString(10)), plateId, t);
        String problem = WhsePlateMoveRules.problem((String) plate.get(0)[0], rows.size(), (UUID) plate.get(0)[1], rows.isEmpty() ? null : rows.get(0).locationId(), toLocationId, destWh.get(0));
        if (problem != null) throw new IllegalStateException(problem);
        for (Row r : rows) {
            String short1 = WhsePlateMoveRules.shortage(r.sku(), r.qty(), r.onHand(), r.allocated());
            if (short1 != null) throw new IllegalStateException(short1);
        }
        String moveRef = UUID.randomUUID().toString();
        for (Row r : rows) {
            // Checked line by line, so room is counted after the lines already moved in this same step.
            List<WhsePutawayRules.Candidate> cand = jdbc.query("""
                    SELECT loc.id, loc.code, loc.location_type, loc.active, loc.capacity_units, loc.pick_sequence,
                           coalesce(sum(inv.qty_on_hand), 0),
                           coalesce(bool_or(inv.item_id = ? AND inv.client_id = ? AND inv.qty_on_hand > 0), false),
                           coalesce(bool_or(inv.client_id <> ? AND inv.qty_on_hand > 0), false)
                      FROM whse_locations loc
                      LEFT JOIN whse_inventory inv ON inv.location_id = loc.id AND inv.tenant_id = loc.tenant_id
                     WHERE loc.tenant_id = ? AND loc.id = ? GROUP BY loc.id""",
                    (rs, n) -> new WhsePutawayRules.Candidate(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBigDecimal(5),
                            rs.getBigDecimal(7), (Integer) rs.getObject(6), rs.getBoolean(8), rs.getBoolean(9)),
                    r.itemId(), r.clientId(), r.clientId(), t, toLocationId);
            if (cand.isEmpty()) throw new ResourceNotFoundException("Location", toLocationId.toString());
            String why = WhsePutawayRules.problem(cand.get(0), r.qty());
            if (why != null) throw new IllegalStateException(why + " Nothing was moved.");
            WhseInventory dest = inventoryService.transfer(tenantId, r.clientId(), r.itemId(), r.locationId(), toLocationId, r.lotId(), r.status(), r.qty(),
                    "TRANSFER", "LICENCE_PLATE", plateId, plateNumber, "Plate moved", actor, "plate:" + moveRef + ":" + r.inventoryId());
            jdbc.update("UPDATE whse_plate_lines SET inventory_id = ?, updated_at = now() WHERE plate_id = ? AND inventory_id = ? AND tenant_id = ?",
                    dest.getId(), plateId, r.inventoryId(), t);
        }
        audit(t, actor, "WHSE_PLATE_MOVED", plateId, "{\"toLocationId\":\"" + toLocationId + "\",\"lines\":" + rows.size() + "}");
        log.info("[Warehousing] WHSE_PLATE_MOVED tenant={} by={} plate={} lines={}", t, actor, plateId, rows.size());
        return load(t, plateId);
    }

    /** Used by the void: a plate with stock on it cannot be voided. */
    public int lineCount(UUID tenant, UUID plateId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_plate_lines WHERE plate_id = ? AND tenant_id = ?", Integer.class, plateId, tenant);
        return n == null ? 0 : n;
    }
}
