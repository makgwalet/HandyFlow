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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/**
 * Label text (ZPL) for locations, items, pallet licence plates and shipping labels. The text is built here and handed back; nothing is sent to a printer.
 * Issuing a licence plate records a new, never-reused number; printing the other labels changes nothing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseLabelService {

    private static final String PLATE_SEQUENCE = "WAREHOUSING_PLATE";

    private final JdbcTemplate jdbc;
    private final TenantSequenceService sequences;
    private final WhsePlateStockService plateStock;

    public record Labels(int labels, String zpl) {}
    public record Plate(UUID id, String plateNumber, UUID warehouseId, String warehouseCode, String status, String voidReason, Instant issuedAt, Instant voidedAt) {}
    public record IssuedPlates(List<Plate> plates, String zpl) {}

    private static void checkIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Choose at least one.");
        if (ids.size() > WhseZpl.MAX_LABELS) throw new IllegalArgumentException("At most " + WhseZpl.MAX_LABELS + " labels at a time.");
        if (new LinkedHashSet<>(ids).size() != ids.size()) throw new IllegalArgumentException("The same one is chosen twice.");
    }

    private static String in(int n) { return String.join(",", java.util.Collections.nCopies(n, "?")); }

    private static Object[] args(UUID tenant, List<UUID> ids) {
        Object[] a = new Object[ids.size() + 1];
        a[0] = tenant;
        for (int i = 0; i < ids.size(); i++) a[i + 1] = ids.get(i);
        return a;
    }

    @Transactional(readOnly = true)
    public Labels locations(TenantId tenantId, List<UUID> ids, WhseZpl.Size size) {
        checkIds(ids);
        List<Object[]> rows = jdbc.query("SELECT id, code, zone, description, barcode FROM whse_locations WHERE tenant_id = ? AND deleted_at IS NULL AND id IN (" + in(ids.size()) + ")",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)}, args(tenantId.getValue(), ids));
        StringBuilder z = new StringBuilder();
        for (UUID id : ids) {
            Object[] r = rows.stream().filter(x -> x[0].equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Location", id.toString()));
            z.append(WhseZpl.location(size, (String) r[1], (String) r[2], (String) r[3], (String) r[4]));
        }
        return new Labels(ids.size(), z.toString());
    }

    @Transactional(readOnly = true)
    public Labels items(TenantId tenantId, List<UUID> ids, int copies, WhseZpl.Size size) {
        checkIds(ids);
        List<Object[]> rows = jdbc.query("""
                SELECT i.id, i.sku, i.description, i.barcode, c.trading_name FROM whse_items i JOIN whse_clients c ON c.id = i.client_id
                 WHERE i.tenant_id = ? AND i.deleted_at IS NULL AND i.id IN (""" + in(ids.size()) + ")",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)}, args(tenantId.getValue(), ids));
        StringBuilder z = new StringBuilder();
        for (UUID id : ids) {
            Object[] r = rows.stream().filter(x -> x[0].equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Item", id.toString()));
            z.append(WhseZpl.item(size, (String) r[4], (String) r[1], (String) r[2], (String) r[3], copies));
        }
        return new Labels(ids.size() * copies, z.toString());
    }

    // ── pallet licence plates ─────────────────────────────────────────────

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_LICENCE_PLATE', ?, ?::jsonb)",
                tenant, actor, name, action, itemId, json);
    }

    /** Issues `count` new plate numbers for a warehouse and returns their labels. Numbers are never reused. */
    @Transactional
    public IssuedPlates issuePlates(TenantId tenantId, UUID warehouseId, int count, WhseZpl.Size size, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        if (count < 1 || count > WhseZpl.MAX_LABELS) throw new IllegalArgumentException("Issue between 1 and " + WhseZpl.MAX_LABELS + " plates at a time.");
        List<String> wh = jdbc.query("SELECT code FROM whse_warehouses WHERE id = ? AND tenant_id = ? AND active AND deleted_at IS NULL", (rs, i) -> rs.getString(1), warehouseId, t);
        if (wh.isEmpty()) throw new IllegalArgumentException("The warehouse was not found or is not active.");
        List<UUID> ids = new ArrayList<>();
        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID id = UUID.randomUUID();
            String number = WhseLabelRules.plateNumber(sequences.nextValue(tenantId, PLATE_SEQUENCE));
            jdbc.update("INSERT INTO whse_license_plates (id, tenant_id, plate_number, warehouse_id, issued_by) VALUES (?, ?, ?, ?, ?)", id, t, number, warehouseId, actor);
            ids.add(id); numbers.add(number);
        }
        audit(t, actor, "WHSE_PLATES_ISSUED", ids.get(0), "{\"count\":" + count + ",\"first\":\"" + numbers.get(0) + "\",\"last\":\"" + numbers.get(count - 1) + "\"}");
        log.info("[Warehousing] WHSE_PLATES_ISSUED tenant={} by={} count={} first={}", t, actor, count, numbers.get(0));
        StringBuilder z = new StringBuilder();
        for (String n : numbers) z.append(WhseZpl.plate(size, n, wh.get(0)));
        return new IssuedPlates(plates(tenantId, ids), z.toString());
    }

    /** Prints labels again for plates already issued. A voided plate cannot be printed. */
    @Transactional(readOnly = true)
    public Labels reprintPlates(TenantId tenantId, List<UUID> ids, WhseZpl.Size size) {
        checkIds(ids);
        List<Plate> found = plates(tenantId, ids);
        StringBuilder z = new StringBuilder();
        for (UUID id : ids) {
            Plate p = found.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Licence plate", id.toString()));
            if (!"ISSUED".equals(p.status())) throw new IllegalStateException(p.plateNumber() + " has been voided and cannot be printed.");
            z.append(WhseZpl.plate(size, p.plateNumber(), p.warehouseCode()));
        }
        return new Labels(ids.size(), z.toString());
    }

    @Transactional
    public Plate voidPlate(TenantId tenantId, UUID id, String reason, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        WhseLabelRules.checkVoidReason(reason);
        List<String> st = jdbc.query("SELECT status FROM whse_license_plates WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), id, t);
        if (st.isEmpty()) throw new ResourceNotFoundException("Licence plate", id.toString());
        if (!"ISSUED".equals(st.get(0))) throw new IllegalStateException("This plate has already been voided.");
        WhsePlateRules.checkCanVoid(plateStock.lineCount(t, id));
        jdbc.update("UPDATE whse_license_plates SET status = 'VOIDED', void_reason = ?, voided_by = ?, voided_at = now() WHERE id = ? AND tenant_id = ?", reason.strip(), actor, id, t);
        audit(t, actor, "WHSE_PLATE_VOIDED", id, "{\"reason\":" + jsonString(reason.strip()) + "}");
        return plates(tenantId, List.of(id)).get(0);
    }

    private static String jsonString(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.append('"').toString();
    }

    @Transactional(readOnly = true)
    public List<Plate> listPlates(TenantId tenantId, UUID warehouseId, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.id, p.plate_number, p.warehouse_id, w.code, p.status, p.void_reason, p.issued_at, p.voided_at
                  FROM whse_license_plates p JOIN whse_warehouses w ON w.id = p.warehouse_id AND w.tenant_id = p.tenant_id WHERE p.tenant_id = ?""");
        List<Object> a = new ArrayList<>(List.of(tenantId.getValue()));
        if (warehouseId != null) { sql.append(" AND p.warehouse_id = ?"); a.add(warehouseId); }
        if (status != null && !status.isBlank()) { sql.append(" AND p.status = ?"); a.add(status.trim().toUpperCase(java.util.Locale.ROOT)); }
        sql.append(" ORDER BY p.plate_number DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> plate(rs), a.toArray());
    }

    private List<Plate> plates(TenantId tenantId, List<UUID> ids) {
        return jdbc.query("""
                SELECT p.id, p.plate_number, p.warehouse_id, w.code, p.status, p.void_reason, p.issued_at, p.voided_at
                  FROM whse_license_plates p JOIN whse_warehouses w ON w.id = p.warehouse_id AND w.tenant_id = p.tenant_id
                 WHERE p.tenant_id = ? AND p.id IN (""" + in(ids.size()) + ") ORDER BY p.plate_number", (rs, i) -> plate(rs), args(tenantId.getValue(), ids));
    }

    private static Plate plate(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Plate(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getTimestamp(7).toInstant(), rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant());
    }
}
