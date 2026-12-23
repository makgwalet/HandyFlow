package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Cold-chain: optional temperature limits per location, readings typed in by staff, and a list of excursions to acknowledge. A reading keeps the limits
 * that applied when it was typed. Nothing is moved, blocked or quarantined automatically. Every change is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseColdService {

    private final JdbcTemplate jdbc;

    public record Limits(UUID locationId, String locationCode, String warehouseCode, BigDecimal minC, BigDecimal maxC, Instant updatedAt) {}
    public record Reading(UUID id, UUID locationId, String locationCode, String warehouseCode, BigDecimal readingC, Instant readAt, String note, BigDecimal minC, BigDecimal maxC,
                          String result, Instant recordedAt, Instant ackAt, String ackNote) {}

    private void needActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_COLD_CHAIN', ?, ?::jsonb)",
                tenant, actor, name, action, itemId, json);
    }

    private void requireLocation(UUID t, UUID locationId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_locations WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, locationId, t);
        if (n == null || n == 0) throw new ResourceNotFoundException("Location", String.valueOf(locationId));
    }

    // ── limits ────────────────────────────────────────────────────────────

    @Transactional
    public Limits setLimits(TenantId tenantId, UUID locationId, BigDecimal min, BigDecimal max, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseColdRules.checkLimits(min, max);
        requireLocation(t, locationId);
        jdbc.update("""
                INSERT INTO whse_location_temp_limits (tenant_id, location_id, min_c, max_c, updated_by, updated_at) VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (location_id) DO UPDATE SET min_c = EXCLUDED.min_c, max_c = EXCLUDED.max_c, updated_by = EXCLUDED.updated_by, updated_at = now()""",
                t, locationId, min, max, actor);
        audit(t, actor, "WHSE_TEMP_LIMITS_SET", locationId, "{\"min\":" + (min == null ? "null" : min.toPlainString()) + ",\"max\":" + (max == null ? "null" : max.toPlainString()) + "}");
        return limits(tenantId, locationId).get(0);
    }

    /** Takes the limits away. Earlier readings keep the limits they were checked against. */
    @Transactional
    public void clearLimits(TenantId tenantId, UUID locationId, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        int n = jdbc.update("DELETE FROM whse_location_temp_limits WHERE location_id = ? AND tenant_id = ?", locationId, t);
        if (n == 0) throw new ResourceNotFoundException("Temperature limits", String.valueOf(locationId));
        audit(t, actor, "WHSE_TEMP_LIMITS_CLEARED", locationId, "{}");
    }

    @Transactional(readOnly = true)
    public List<Limits> limits(TenantId tenantId, UUID locationId) {
        String sql = """
                SELECT l.location_id, loc.code, w.code, l.min_c, l.max_c, l.updated_at
                  FROM whse_location_temp_limits l JOIN whse_locations loc ON loc.id = l.location_id JOIN whse_warehouses w ON w.id = loc.warehouse_id
                 WHERE l.tenant_id = ?""" + (locationId == null ? "" : " AND l.location_id = ?") + " ORDER BY w.code, loc.code";
        Object[] args = locationId == null ? new Object[]{tenantId.getValue()} : new Object[]{tenantId.getValue(), locationId};
        return jdbc.query(sql, (rs, i) -> new Limits(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getTimestamp(6).toInstant()), args);
    }

    // ── readings ──────────────────────────────────────────────────────────

    @Transactional
    public Reading record(TenantId tenantId, UUID locationId, BigDecimal readingC, Instant readAt, String note, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseColdRules.checkReading(readingC);
        WhseColdRules.checkNote(note, "The note");
        Instant at = readAt == null ? Instant.now() : readAt;
        WhseColdRules.checkReadAt(at, Instant.now());
        requireLocation(t, locationId);
        List<BigDecimal[]> lim = jdbc.query("SELECT min_c, max_c FROM whse_location_temp_limits WHERE location_id = ? AND tenant_id = ?",
                (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2)}, locationId, t);
        BigDecimal min = lim.isEmpty() ? null : lim.get(0)[0], max = lim.isEmpty() ? null : lim.get(0)[1];
        String result = WhseColdRules.classify(readingC, min, max);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO whse_temperature_readings (id, tenant_id, location_id, reading_c, read_at, note, min_c, max_c, result, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, t, locationId, readingC, java.sql.Timestamp.from(at), note == null || note.isBlank() ? null : note.strip(), min, max, result, actor);
        audit(t, actor, "WHSE_TEMP_READING", id, "{\"result\":\"" + result + "\"}");
        if (WhseColdRules.isExcursion(result)) log.warn("[Warehousing] WHSE_TEMP_EXCURSION tenant={} location={} result={}", t, locationId, result);
        return readings(tenantId, null, null, null, false, false, id).get(0);
    }

    /** Someone has seen an excursion and says what was done. The reading itself is never changed. */
    @Transactional
    public Reading acknowledge(TenantId tenantId, UUID readingId, String note, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseColdRules.checkAckNote(note);
        List<String> found = jdbc.query("SELECT result || '|' || COALESCE(ack_at::text, '') FROM whse_temperature_readings WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), readingId, t);
        if (found.isEmpty()) throw new ResourceNotFoundException("Temperature reading", readingId.toString());
        String[] parts = found.get(0).split("\\|", -1);
        if (!WhseColdRules.isExcursion(parts[0])) throw new IllegalStateException("Only a reading outside its limits needs acknowledging.");
        if (!parts[1].isEmpty()) throw new IllegalStateException("This reading has already been acknowledged.");
        jdbc.update("UPDATE whse_temperature_readings SET ack_by = ?, ack_at = now(), ack_note = ? WHERE id = ? AND tenant_id = ?", actor, note.strip(), readingId, t);
        audit(t, actor, "WHSE_TEMP_EXCURSION_ACKNOWLEDGED", readingId, "{}");
        return readings(tenantId, null, null, null, false, false, readingId).get(0);
    }

    /** Readings, newest first (at most 500). `excursionsOnly` leaves out OK and unchecked ones; `openOnly` leaves out acknowledged excursions. */
    @Transactional(readOnly = true)
    public List<Reading> readings(TenantId tenantId, UUID locationId, Instant from, Instant to, boolean excursionsOnly, boolean openOnly, UUID readingId) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.location_id, loc.code, w.code, r.reading_c, r.read_at, r.note, r.min_c, r.max_c, r.result, r.recorded_at, r.ack_at, r.ack_note
                  FROM whse_temperature_readings r JOIN whse_locations loc ON loc.id = r.location_id JOIN whse_warehouses w ON w.id = loc.warehouse_id
                 WHERE r.tenant_id = ?""");
        List<Object> a = new ArrayList<>(List.of(tenantId.getValue()));
        if (readingId != null) { sql.append(" AND r.id = ?"); a.add(readingId); }
        if (locationId != null) { sql.append(" AND r.location_id = ?"); a.add(locationId); }
        if (from != null) { sql.append(" AND r.read_at >= ?"); a.add(java.sql.Timestamp.from(from)); }
        if (to != null) { sql.append(" AND r.read_at < ?"); a.add(java.sql.Timestamp.from(to)); }
        if (excursionsOnly || openOnly) sql.append(" AND r.result IN ('LOW', 'HIGH')");
        if (openOnly) sql.append(" AND r.ack_at IS NULL");
        sql.append(" ORDER BY r.read_at DESC, r.recorded_at DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> new Reading(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getString(10), rs.getTimestamp(11).toInstant(),
                rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(), rs.getString(13)), a.toArray());
    }
}
