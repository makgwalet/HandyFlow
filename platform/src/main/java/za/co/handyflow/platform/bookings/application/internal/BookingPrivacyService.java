package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.PrivacyRules;
import za.co.handyflow.platform.bookings.dto.PrivacyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * POPIA tools for the business's customers' details held in Bookings: export one person's bookings, remove their personal details
 * (the booking stays, for the diary and the figures), a retention period, and a log of who did what. Customers are found by email, phone or both.
 * Removal only touches finished appointments (completed, cancelled, no-show); waiting, confirmed and under-way bookings are left and counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingPrivacyService {

    private final JdbcTemplate jdbc;
    private final BookingClock clock;

    // ── Export ────────────────────────────────────────────────────────────────

    @Transactional
    public ExportResponse export(TenantId tenantId, Lookup who) {
        check(who);
        Match m = match(who);
        List<ExportRow> rows = jdbc.query("""
                SELECT b.booking_number, b.booking_date, b.start_time, s.name AS service, st.name AS staff, b.status, b.price, b.client_name, b.client_email,
                       b.client_phone, b.notes, b.cancellation_reason, b.source, b.consent_at, b.created_at, b.anonymised_at
                  FROM bookings b
                  LEFT JOIN booking_services s ON s.id = b.service_id AND s.tenant_id = b.tenant_id
                  LEFT JOIN booking_staff st ON st.id = b.staff_id AND st.tenant_id = b.tenant_id
                 WHERE b.tenant_id = ? AND (""" + m.sql + """
                 ) ORDER BY b.booking_date DESC, b.start_time DESC LIMIT 1000""",
                (rs, i) -> new ExportRow(rs.getString("booking_number"), str(rs.getObject("booking_date")), str(rs.getObject("start_time")), rs.getString("service"),
                        rs.getString("staff"), rs.getString("status"), str(rs.getBigDecimal("price")), rs.getString("client_name"), rs.getString("client_email"),
                        rs.getString("client_phone"), rs.getString("notes"), rs.getString("cancellation_reason"), rs.getString("source"),
                        str(rs.getObject("consent_at")), str(rs.getObject("created_at")), rs.getObject("anonymised_at") != null),
                m.args(tenantId));
        record(tenantId, "EXPORT", who, rows.size());
        return new ExportResponse(rows.size(), rows);
    }

    // ── Removal ───────────────────────────────────────────────────────────────

    @Transactional
    public RemoveResponse remove(TenantId tenantId, Lookup who) {
        check(who);
        Match m = match(who);
        int removed = jdbc.update(CLEAR + " AND (" + m.sql + ")", m.args(tenantId));
        Integer kept = jdbc.queryForObject("SELECT count(*) FROM bookings WHERE tenant_id = ? AND anonymised_at IS NULL AND status NOT IN ('COMPLETED','CANCELLED','NO_SHOW') AND (" + m.sql + ")",
                Integer.class, m.args(tenantId));
        record(tenantId, "REMOVE", who, removed);
        log.info("[Bookings] Removed personal details from {} booking(s), {} left (still active) tenant={}", removed, kept, tenantId);
        return new RemoveResponse(removed, kept == null ? 0 : kept);
    }

    /** Clears the personal fields of finished appointments. The row stays so the diary and the figures still add up. */
    private static final String CLEAR = """
            UPDATE bookings b SET client_name = 'Removed', client_email = NULL, client_phone = NULL, notes = NULL, internal_notes = NULL,
                   cancellation_reason = NULL, manage_token = NULL, customer_id = NULL, anonymised_at = now(), updated_at = now()
             WHERE tenant_id = ? AND anonymised_at IS NULL AND status IN ('COMPLETED','CANCELLED','NO_SHOW')""";

    // ── Retention ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public RetentionResponse retention(TenantId tenantId) {
        List<Integer> r = jdbc.query("SELECT retention_months FROM booking_privacy_settings WHERE tenant_id = ?", (rs, i) -> (Integer) rs.getObject(1), tenantId.getValue());
        return new RetentionResponse(r.isEmpty() ? null : r.get(0));
    }

    @Transactional
    public RetentionResponse setRetention(TenantId tenantId, Integer months) {
        if (!PrivacyRules.validRetention(months)) throw new HandyFlowException("Choose between 6 and 120 months, or leave it empty to keep details until you remove them.", HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_RETENTION");
        jdbc.update("""
                INSERT INTO booking_privacy_settings (tenant_id, retention_months, updated_at) VALUES (?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET retention_months = EXCLUDED.retention_months, updated_at = now()""", tenantId.getValue(), months);
        log.info("[Bookings] Retention set to {} months tenant={}", months, tenantId);
        return new RetentionResponse(months);
    }

    /** Businesses that have set a retention period. Used by the nightly job. */
    public List<UUID> tenantsWithRetention() {
        return jdbc.query("SELECT tenant_id FROM booking_privacy_settings WHERE retention_months IS NOT NULL", (rs, i) -> rs.getObject(1, UUID.class));
    }

    /** Removes the details of finished appointments past one business's retention period. Returns how many bookings were cleared. */
    @Transactional
    public int applyRetention(TenantId tenantId) {
        Integer months = retention(tenantId).months();
        if (months == null) return 0;
        LocalDate cutoff = PrivacyRules.retentionCutoff(clock.now().toLocalDate(), months);
        int n = jdbc.update(CLEAR + " AND booking_date < ?", tenantId.getValue(), cutoff);
        if (n > 0) {
            jdbc.update("INSERT INTO booking_privacy_log (tenant_id, user_name, action, subject, affected) VALUES (?, 'Retention period', 'RETENTION', ?, ?)",
                    tenantId.getValue(), "appointments before " + cutoff, n);
            log.info("[Bookings] Retention removed details from {} booking(s) before {} tenant={}", n, cutoff, tenantId);
        }
        return n;
    }

    // ── Log ───────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<LogEntry> log(TenantId tenantId) {
        return jdbc.query("SELECT user_name, action, subject, affected, at FROM booking_privacy_log WHERE tenant_id = ? ORDER BY at DESC LIMIT 100",
                (rs, i) -> new LogEntry(rs.getString("user_name"), rs.getString("action"), rs.getString("subject"), rs.getInt("affected"),
                        rs.getTimestamp("at").toInstant()), tenantId.getValue());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private record Match(String sql, String email, String phone) {
        Object[] args(TenantId t) {
            java.util.ArrayList<Object> a = new java.util.ArrayList<>();
            a.add(t.getValue());
            if (email != null) a.add(email);
            if (phone != null) a.add(phone);
            return a.toArray();
        }
    }

    private static Match match(Lookup who) {
        String e = PrivacyRules.email(who.email());
        String p = PrivacyRules.phoneKey(who.phone());
        boolean hasE = !e.isEmpty(), hasP = PrivacyRules.digits(who.phone()).length() >= 7;
        String sql = (hasE ? "lower(b.client_email) = ?" : "") + (hasE && hasP ? " OR " : "") + (hasP ? "right(regexp_replace(coalesce(b.client_phone,''), '[^0-9]', '', 'g'), 9) = ?" : "");
        return new Match(sql, hasE ? e : null, hasP ? p : null);
    }

    private static void check(Lookup who) {
        String problem = PrivacyRules.lookupProblem(who.email(), who.phone());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_LOOKUP");
    }

    private void record(TenantId tenantId, String action, Lookup who, int affected) {
        jdbc.update("INSERT INTO booking_privacy_log (tenant_id, user_id, user_name, action, subject, affected) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), action, PrivacyRules.subject(who.email(), who.phone()), affected);
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
}
