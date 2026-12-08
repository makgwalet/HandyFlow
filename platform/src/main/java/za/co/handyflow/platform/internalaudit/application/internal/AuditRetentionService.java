package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Retention years, legal holds and the retention register (V1136). Nothing here deletes anything. */
@Service
@RequiredArgsConstructor
public class AuditRetentionService {

    public record Hold(UUID id, UUID engagementId, String engagementName, String reason, UUID placedBy, Instant placedAt, UUID releasedBy, Instant releasedAt, String releaseReason) {
        public boolean active() { return releasedAt == null; }
    }
    public record Row(UUID engagementId, String name, String status, LocalDate endDate, LocalDate issuedOn, LocalDate retainUntil, String state, String holdReason) {}
    public record Register(int years, List<Row> engagements, List<Hold> holds, String notice) {}

    static final String NOTICE = "Past retention means a person may consider disposing of the records. Nothing is deleted automatically, and disposal is not built into this module.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public int years(UUID tenant) {
        List<Integer> r = jdbc.queryForList("SELECT retention_years FROM audit_retention_settings WHERE tenant_id = ?", Integer.class, tenant);
        return r.isEmpty() ? RetentionRules.DEFAULT_YEARS : r.get(0);
    }

    @Transactional
    public int setYears(TenantId tenant, int years, UUID by) {
        String problem = RetentionRules.yearsProblem(years);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, RetentionRules.INVALID_CODE);
        int before = years(tenant.getValue());
        jdbc.update("INSERT INTO audit_retention_settings (tenant_id, retention_years, updated_by, updated_at) VALUES (?,?,?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET retention_years = EXCLUDED.retention_years, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), years, by);
        trail.record(tenant, "AUDIT_RETENTION_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), Map.of("years", before), Map.of("years", years));
        return years;
    }

    @Transactional(readOnly = true)
    public Register register(TenantId tenant, LocalDate today) {
        UUID t = tenant.getValue();
        int years = years(t);
        List<Hold> holds = holds(t);
        boolean allHeld = holds.stream().anyMatch(h -> h.active() && h.engagementId() == null);
        List<Row> rows = jdbc.query("""
                SELECT e.id, e.name, e.status, e.end_date, (SELECT max(r.issued_at) FROM audit_reports r WHERE r.tenant_id = e.tenant_id AND r.engagement_id = e.id AND r.status = 'ISSUED')
                  FROM audit_engagements e WHERE e.tenant_id = ? ORDER BY e.name""", (rs, i) -> {
            LocalDate end = rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate();
            LocalDate issued = rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant().atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate();
            UUID id = (UUID) rs.getObject(1);
            String reason = holds.stream().filter(h -> h.active() && (h.engagementId() == null || h.engagementId().equals(id))).map(Hold::reason).findFirst().orElse(null);
            LocalDate until = RetentionRules.retainUntil(end, issued, years);
            return new Row(id, rs.getString(2), rs.getString(3), end, issued, until, RetentionRules.state(rs.getString(3), allHeld || reason != null, until, today).name(), reason);
        }, t);
        return new Register(years, rows, holds, NOTICE);
    }

    @Transactional(readOnly = true)
    public List<Hold> holds(UUID tenant) {
        return jdbc.query("""
                SELECT h.id, h.engagement_id, e.name, h.reason, h.placed_by, h.placed_at, h.released_by, h.released_at, h.release_reason
                  FROM audit_legal_holds h LEFT JOIN audit_engagements e ON e.id = h.engagement_id
                 WHERE h.tenant_id = ? ORDER BY (h.released_at IS NULL) DESC, h.placed_at DESC""", AuditRetentionService::mapHold, tenant);
    }

    private static Hold mapHold(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Hold((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3) == null ? "All engagements" : rs.getString(3), rs.getString(4), (UUID) rs.getObject(5),
                rs.getTimestamp(6).toInstant(), (UUID) rs.getObject(7), rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getString(9));
    }

    /** Places a hold on one engagement, or on all when {@code engagementId} is null. */
    @Transactional
    public Register place(TenantId tenant, UUID engagementId, String reason, UUID by, LocalDate today) {
        String problem = RetentionRules.reasonProblem(reason, "Say why the records are held");
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, RetentionRules.INVALID_CODE);
        if (engagementId != null && jdbc.queryForObject("SELECT count(*) FROM audit_engagements WHERE tenant_id = ? AND id = ?", Integer.class, tenant.getValue(), engagementId) == 0)
            throw new ResourceNotFoundException("AuditEngagement", engagementId.toString());
        jdbc.update("INSERT INTO audit_legal_holds (tenant_id, engagement_id, reason, placed_by) VALUES (?,?,?,?)", tenant.getValue(), engagementId, reason.trim(), by);
        trail.record(tenant, "AUDIT_LEGAL_HOLD_PLACED", "AUDIT_ENGAGEMENT", engagementId == null ? tenant.getValue() : engagementId, null,
                Map.of("scope", engagementId == null ? "ALL" : engagementId.toString(), "reason", reason.trim()));
        return register(tenant, today);
    }

    @Transactional
    public Register release(TenantId tenant, UUID holdId, String reason, UUID by, LocalDate today) {
        String problem = RetentionRules.reasonProblem(reason, "Say why the hold is released");
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, RetentionRules.INVALID_CODE);
        int n = jdbc.update("UPDATE audit_legal_holds SET released_by = ?, released_at = now(), release_reason = ? WHERE tenant_id = ? AND id = ? AND released_at IS NULL",
                by, reason.trim(), tenant.getValue(), holdId);
        if (n == 0) throw new HandyFlowException("That hold does not exist or was already released.", HttpStatus.CONFLICT, "INVALID_STATUS");
        trail.record(tenant, "AUDIT_LEGAL_HOLD_RELEASED", "AUDIT_LEGAL_HOLD", holdId, null, Map.of("reason", reason.trim()));
        return register(tenant, today);
    }

    /** The reason of an active hold that covers this engagement (its own, or one on all engagements), or null. */
    @Transactional(readOnly = true)
    public String activeHoldReason(UUID tenant, UUID engagementId) {
        List<String> r = jdbc.queryForList("SELECT reason FROM audit_legal_holds WHERE tenant_id = ? AND released_at IS NULL AND (engagement_id IS NULL OR engagement_id = ?) LIMIT 1",
                String.class, tenant, engagementId);
        return r.isEmpty() ? null : r.get(0);
    }

    /** Throws 409 LEGAL_HOLD when the engagement is held. */
    public void requireNotHeld(UUID tenant, UUID engagementId) {
        String reason = activeHoldReason(tenant, engagementId);
        if (reason != null) throw new HandyFlowException(RetentionRules.heldMessage(reason), HttpStatus.CONFLICT, RetentionRules.HELD_CODE);
    }
}
