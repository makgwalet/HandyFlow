package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.PropertyPrivacyRules;
import za.co.handyflow.platform.shared.EncryptedValue;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/** POPIA for tenants of a property: consent record, data-subject export, export log, retention (anonymise after the retention years), ID encryption. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyPrivacyService {

    public static final Set<String> PURPOSES = Set.of("PROCESSING", "MARKETING", "CREDIT_CHECK");
    private static final int BATCH = 200;

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final PropertyGovernanceService governance;
    private final FieldEncryptionService encryption;

    public record Consent(String purpose, boolean given, String source, UUID recordedBy, java.time.LocalDateTime recordedAt) {}
    public record ExportLogRow(UUID id, String kind, UUID leaseId, UUID byUser, java.time.LocalDateTime at, String note) {}

    // ── consent ───────────────────────────────────────────────────────────────

    @Transactional
    public Consent recordConsent(TenantId t, UUID leaseId, String purpose, boolean given, String source, UUID user) {
        String p = purpose == null ? "" : purpose.trim().toUpperCase();
        if (!PURPOSES.contains(p)) throw new HandyFlowException("Purpose must be PROCESSING, MARKETING or CREDIT_CHECK", HttpStatus.BAD_REQUEST, "BAD_PURPOSE");
        requireLease(t, leaseId);
        String src = source == null || source.isBlank() ? "STAFF" : source.trim().toUpperCase();
        jdbc.update("INSERT INTO property_consents (id, tenant_id, lease_id, purpose, given, source, recorded_by) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), leaseId, p, given, src.length() > 30 ? src.substring(0, 30) : src, user);
        return new Consent(p, given, src, user, java.time.LocalDateTime.now());
    }

    /** The latest answer per purpose. A purpose never answered is not listed (and counts as not given). */
    public List<Consent> consents(TenantId t, UUID leaseId) {
        requireLease(t, leaseId);
        return jdbc.query("""
                SELECT DISTINCT ON (purpose) purpose, given, source, recorded_by, recorded_at FROM property_consents
                 WHERE tenant_id = ? AND lease_id = ? ORDER BY purpose, recorded_at DESC""",
                (rs, i) -> new Consent(rs.getString(1), rs.getBoolean(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getTimestamp(5).toLocalDateTime()),
                t.getValue(), leaseId);
    }

    /** Whether the tenant has said yes to {@code purpose} (latest answer wins). */
    public boolean hasConsent(TenantId t, UUID leaseId, String purpose) {
        return consents(t, leaseId).stream().anyMatch(c -> c.purpose().equals(purpose) && c.given());
    }

    // ── data-subject export ───────────────────────────────────────────────────

    /** Everything held about one lease's tenant, as plain data. The ID number is shown masked. Each call is written to the export log. */
    @Transactional
    public Map<String, Object> exportSubject(TenantId t, UUID leaseId, UUID user) {
        requireLease(t, leaseId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("generatedAt", java.time.LocalDateTime.now().toString());
        Map<String, Object> lease = jdbc.queryForMap("""
                SELECT l.lessee_name AS name, l.lessee_id_number AS id_number, l.lessee_email AS email, l.lessee_phone AS phone,
                       l.start_date, l.end_date, l.status, l.monthly_rent, l.deposit_amount, l.anonymised_at, u.unit_number AS unit
                  FROM leases l LEFT JOIN property_units u ON u.id = l.unit_id WHERE l.id = ? AND l.tenant_id = ?""", leaseId, t.getValue());
        Object id = lease.get("id_number");
        lease.put("id_number", id == null ? null : PropertyPrivacyRules.maskId(decryptId(id.toString())));
        out.put("lease", lease);
        out.put("ledger", ledger.ledger(t, leaseId));
        out.put("consents", consents(t, leaseId));
        out.put("notices", jdbc.queryForList("SELECT notice_type, notice_number, given_on, sent_at, acknowledged_at FROM lease_notices WHERE lease_id = ? ORDER BY given_on", leaseId));
        out.put("maintenanceRequests", jdbc.queryForList("SELECT title, category, status, created_at FROM maintenance_requests WHERE lease_id = ? ORDER BY created_at", leaseId));
        log(t, "SUBJECT_EXPORT", leaseId, user, "Personal data export for one tenant");
        return out;
    }

    public List<ExportLogRow> exportLog(TenantId t) {
        return jdbc.query("SELECT id, kind, lease_id, by_user, at, note FROM property_data_exports WHERE tenant_id = ? ORDER BY at DESC LIMIT 300",
                (rs, i) -> new ExportLogRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                        rs.getTimestamp(5).toLocalDateTime(), rs.getString(6)), t.getValue());
    }

    /** Writes one line to the export log. Other exports (statement send, CSV) call this too. */
    public void log(TenantId t, String kind, UUID leaseId, UUID user, String note) {
        jdbc.update("INSERT INTO property_data_exports (id, tenant_id, kind, lease_id, by_user, note) VALUES (?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), kind, leaseId, user, note);
    }

    // ── retention ─────────────────────────────────────────────────────────────

    public record RetentionResult(int anonymised, int checked) {}

    /** Anonymises leases past the retention period with nothing owing. Money rows stay (the law needs them); names, ID, email and phone go. */
    @Transactional
    public RetentionResult runRetention(TenantId t, LocalDate today, UUID user) {
        int years = governance.settings(t).retentionYears();
        List<Map<String, Object>> cand = jdbc.queryForList("""
                SELECT id, status, end_date FROM leases WHERE tenant_id = ? AND anonymised_at IS NULL AND status <> 'ACTIVE' AND end_date IS NOT NULL
                   AND end_date < ? ORDER BY end_date LIMIT ?""", t.getValue(), today.minusYears(years), BATCH);
        int done = 0;
        for (Map<String, Object> c : cand) {
            UUID id = (UUID) c.get("id");
            boolean open = !ledger.openCharges(t, id).isEmpty();
            if (!PropertyPrivacyRules.dueForAnonymising((String) c.get("status"), ((java.sql.Date) c.get("end_date")).toLocalDate(), false, years, today, open)) continue;
            anonymise(t, id);
            log(t, "RETENTION_ANONYMISE", id, user, "Retention period of " + years + " years over");
            done++;
        }
        if (done > 0) log.info("[Property] tenant={} anonymised {} lease(s) past retention", t.getValue(), done);
        return new RetentionResult(done, cand.size());
    }

    /** Anonymises one lease on request (a data-subject erasure request). Refused while the lease is active or money is owing. */
    @Transactional
    public void erase(TenantId t, UUID leaseId, UUID user) {
        Map<String, Object> l = requireLease(t, leaseId);
        if ("ACTIVE".equals(l.get("status"))) throw new HandyFlowException("The lease is still active", HttpStatus.CONFLICT, "LEASE_ACTIVE");
        if (!ledger.openCharges(t, leaseId).isEmpty()) throw new HandyFlowException("Money is still owing on this lease", HttpStatus.CONFLICT, "OWING");
        anonymise(t, leaseId);
        log(t, "ERASURE", leaseId, user, "Erasure request carried out");
    }

    private void anonymise(TenantId t, UUID leaseId) {
        jdbc.update("""
                UPDATE leases SET lessee_name = 'Anonymised tenant', lessee_id_number = NULL, lessee_email = NULL, lessee_phone = NULL, notes = NULL,
                       anonymised_at = NOW(), updated_at = NOW() WHERE id = ? AND tenant_id = ?""", leaseId, t.getValue());
        jdbc.update("DELETE FROM prop_portal_access_grants WHERE lease_id = ? AND tenant_id = ?", leaseId, t.getValue());
    }

    // ── ID numbers at rest ────────────────────────────────────────────────────

    /** Encrypts ID numbers saved before encryption was switched on. Safe to repeat. */
    @Transactional
    public int encryptExistingIds(TenantId t) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, lessee_id_number FROM leases WHERE tenant_id = ? AND lessee_id_number IS NOT NULL AND lessee_id_number NOT LIKE ? LIMIT ?",
                t.getValue(), EncryptedValue.PREFIX + "%", 1000);
        for (Map<String, Object> r : rows)
            jdbc.update("UPDATE leases SET lessee_id_number = ? WHERE id = ?", EncryptedValue.wrap(encryption.encrypt((String) r.get("lessee_id_number"))), r.get("id"));
        return rows.size();
    }

    private String decryptId(String stored) {
        return EncryptedValue.isEncrypted(stored) ? encryption.decrypt(EncryptedValue.unwrap(stored)) : stored;
    }

    private Map<String, Object> requireLease(TenantId t, UUID leaseId) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT id, status FROM leases WHERE id = ? AND tenant_id = ?", leaseId, t.getValue());
        if (l.isEmpty()) throw new ResourceNotFoundException("Lease", leaseId.toString());
        return l.get(0);
    }
}
