package za.co.handyflow.platform.property.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.PropertyPrivacyRules;
import za.co.handyflow.platform.property.dto.DepositDtos.SettleRequest;
import za.co.handyflow.platform.property.dto.LedgerDtos.CreditRequest;
import za.co.handyflow.platform.property.dto.UpdateLeaseRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Second-person approval for waivers, large refunds and rent changes, plus the settings that switch it on and the
 * per-user property scope (PR-8). A request keeps the original request body and carries it out, as the person who asked,
 * only when someone else approves it.
 */
@Service
@RequiredArgsConstructor
public class PropertyGovernanceService {

    public static final String WAIVER = "WAIVER", REFUND = "REFUND", RENT_CHANGE = "RENT_CHANGE", RENEW = "RENEW", ESCALATE = "ESCALATE";

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final DepositService deposits;
    private final PropertyService propertyService;
    private final SeparationOfDutiesChecker separation;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    public record Settings(BigDecimal approveWaiverOver, BigDecimal approveRefundOver, boolean approveRentChange, int retentionYears) {}
    public record Row(UUID id, String kind, UUID leaseId, String lessee, String summary, BigDecimal amount, String status,
                      UUID requestedBy, java.time.LocalDateTime requestedAt, UUID decidedBy, java.time.LocalDateTime decidedAt, String note) {}

    // ── settings ──────────────────────────────────────────────────────────────

    public Settings settings(TenantId t) {
        List<Settings> l = jdbc.query("SELECT approve_waiver_over, approve_refund_over, approve_rent_change, retention_years FROM property_governance_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBoolean(3), rs.getInt(4)), t.getValue());
        return l.isEmpty() ? new Settings(null, null, false, 5) : l.get(0);
    }

    @Transactional
    public Settings save(TenantId t, Settings s) {
        if (s.retentionYears() < 1 || s.retentionYears() > 30)
            throw new HandyFlowException("Retention must be between 1 and 30 years", HttpStatus.BAD_REQUEST, "BAD_RETENTION");
        jdbc.update("""
                INSERT INTO property_governance_settings (tenant_id, approve_waiver_over, approve_refund_over, approve_rent_change, retention_years, updated_at)
                VALUES (?,?,?,?,?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET approve_waiver_over = EXCLUDED.approve_waiver_over, approve_refund_over = EXCLUDED.approve_refund_over,
                    approve_rent_change = EXCLUDED.approve_rent_change, retention_years = EXCLUDED.retention_years, updated_at = NOW()""",
                t.getValue(), s.approveWaiverOver(), s.approveRefundOver(), s.approveRentChange(), s.retentionYears());
        return settings(t);
    }

    // ── gates (return the request id when approval is needed, otherwise null and the caller goes ahead) ───────────

    @Transactional
    public UUID gateWaiver(TenantId t, UUID leaseId, CreditRequest r, UUID user) {
        if (!PropertyPrivacyRules.overLimit(settings(t).approveWaiverOver(), r.amount())) return null;
        return request(t, WAIVER, leaseId, "Waive " + r.amount().setScale(2) + ": " + r.reason(), r.amount(), r, user);
    }

    @Transactional
    public UUID gateRefund(TenantId t, UUID leaseId, SettleRequest r, UUID user) {
        BigDecimal limit = settings(t).approveRefundOver();
        if (limit == null) return null;
        BigDecimal refund = deposits.statement(t, leaseId, LocalDate.now()).refundIfSettledToday();
        if (!PropertyPrivacyRules.overLimit(limit, refund)) return null;
        return request(t, REFUND, leaseId, "Settle deposit and refund " + refund.setScale(2), refund, r, user);
    }

    @Transactional
    public UUID gateRent(TenantId t, UUID leaseId, UpdateLeaseRequest r, UUID user) {
        if (r.monthlyRent() == null) return null;
        BigDecimal current = jdbc.queryForObject("SELECT monthly_rent FROM leases WHERE id = ? AND tenant_id = ?", BigDecimal.class, leaseId, t.getValue());
        if (!PropertyPrivacyRules.rentChangeNeedsApproval(settings(t).approveRentChange(), current, r.monthlyRent())) return null;
        return request(t, RENT_CHANGE, leaseId, "Change rent from " + current.setScale(2) + " to " + r.monthlyRent().setScale(2), r.monthlyRent(), r, user);
    }

    @Transactional
    public UUID gateRenew(TenantId t, UUID leaseId, za.co.handyflow.platform.property.dto.RenewLeaseRequest r, UUID user) {
        List<java.util.Map<String, Object>> l = jdbc.queryForList("SELECT monthly_rent, escalation_rate FROM leases WHERE id = ? AND tenant_id = ?", leaseId, t.getValue());
        if (l.isEmpty()) return null;                                  // the real call will say "not found"
        BigDecimal current = (BigDecimal) l.get(0).get("monthly_rent");
        BigDecimal proposed = PropertyPrivacyRules.renewedRent(current, (BigDecimal) l.get(0).get("escalation_rate"), r.newMonthlyRent());
        if (!PropertyPrivacyRules.rentChangeNeedsApproval(settings(t).approveRentChange(), current, proposed)) return null;
        return request(t, RENEW, leaseId, "Renew to " + r.newEndDate() + ", rent from " + current.setScale(2) + " to " + proposed.setScale(2), proposed, r, user);
    }

    @Transactional
    public UUID gateEscalate(TenantId t, UUID leaseId, za.co.handyflow.platform.property.dto.EscalateLeaseRequest r, UUID user) {
        List<BigDecimal> l = jdbc.queryForList("SELECT monthly_rent FROM leases WHERE id = ? AND tenant_id = ?", BigDecimal.class, leaseId, t.getValue());
        if (l.isEmpty()) return null;
        BigDecimal current = l.get(0);
        BigDecimal proposed = PropertyPrivacyRules.escalatedRent(current, r.escalationPercent(), r.newMonthlyRent());
        if (proposed == null || !PropertyPrivacyRules.rentChangeNeedsApproval(settings(t).approveRentChange(), current, proposed)) return null;
        return request(t, ESCALATE, leaseId, "Raise rent from " + current.setScale(2) + " to " + proposed.setScale(2), proposed, r, user);
    }

    private UUID request(TenantId t, String kind, UUID leaseId, String summary, BigDecimal amount, Object body, UUID user) {
        if (user == null) throw new HandyFlowException("Sign in again", HttpStatus.UNAUTHORIZED, "NO_USER");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO property_approvals (id, tenant_id, kind, lease_id, summary, amount, payload, requested_by) VALUES (?,?,?,?,?,?,?,?)",
                    id, t.getValue(), kind, leaseId, summary.length() > 300 ? summary.substring(0, 300) : summary, amount, mapper.writeValueAsString(body), user);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new HandyFlowException("Could not save the request", HttpStatus.INTERNAL_SERVER_ERROR, "APPROVAL_SAVE");
        }
        return id;
    }

    // ── the approver's side ───────────────────────────────────────────────────

    public List<Row> list(TenantId t, String status) {
        return jdbc.query("""
                SELECT a.id, a.kind, a.lease_id, l.lessee_name, a.summary, a.amount, a.status, a.requested_by, a.requested_at, a.decided_by, a.decided_at, a.decision_note
                  FROM property_approvals a LEFT JOIN leases l ON l.id = a.lease_id
                 WHERE a.tenant_id = ? AND (?::text IS NULL OR a.status = ?) ORDER BY a.requested_at DESC LIMIT 300""",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
                        rs.getBigDecimal(6), rs.getString(7), rs.getObject(8, UUID.class), rs.getTimestamp(9).toLocalDateTime(), rs.getObject(10, UUID.class),
                        rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toLocalDateTime(), rs.getString(12)),
                t.getValue(), status, status);
    }

    private record Pending(String kind, UUID leaseId, String payload, UUID requestedBy) {}

    private Pending pending(TenantId t, UUID id) {
        List<Pending> l = jdbc.query("SELECT kind, lease_id, payload, requested_by, status FROM property_approvals WHERE id = ? AND tenant_id = ?",
                (rs, i) -> rs.getString(5).equals("PENDING") ? new Pending(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class)) : null,
                id, t.getValue());
        if (l.isEmpty()) throw new ResourceNotFoundException("Approval", id.toString());
        if (l.get(0) == null) throw new HandyFlowException("This request was already decided", HttpStatus.CONFLICT, "ALREADY_DECIDED");
        return l.get(0);
    }

    /** Carries out the saved request as the person who asked. Someone other than the requester must approve (unless nobody else could). */
    @Transactional
    public void approve(TenantId t, UUID id, UUID approver, String note) {
        Pending p = pending(t, id);
        separation.require(t, "PROPERTY_APPROVE", p.requestedBy(), approver, "You cannot approve your own request", "PROPERTY_APPROVAL", id, p.kind());
        try {
            switch (p.kind()) {
                case WAIVER -> { CreditRequest r = mapper.readValue(p.payload(), CreditRequest.class);
                    ledger.credit(t, p.leaseId(), r.chargeId(), r.amount(), r.reason().trim(), p.requestedBy()); }
                case REFUND -> deposits.settle(t, p.leaseId(), mapper.readValue(p.payload(), SettleRequest.class), p.requestedBy());
                case RENT_CHANGE -> propertyService.updateLease(t, p.leaseId(), mapper.readValue(p.payload(), UpdateLeaseRequest.class));
                case RENEW -> propertyService.renewLease(t, p.leaseId(), mapper.readValue(p.payload(), za.co.handyflow.platform.property.dto.RenewLeaseRequest.class));
                case ESCALATE -> propertyService.escalateLease(t, p.leaseId(), mapper.readValue(p.payload(), za.co.handyflow.platform.property.dto.EscalateLeaseRequest.class));
                default -> throw new HandyFlowException("Unknown request", HttpStatus.BAD_REQUEST, "BAD_KIND");
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new HandyFlowException("The saved request could not be read", HttpStatus.INTERNAL_SERVER_ERROR, "APPROVAL_READ");
        }
        jdbc.update("UPDATE property_approvals SET status = 'APPROVED', decided_by = ?, decided_at = NOW(), decision_note = ? WHERE id = ?", approver, trim(note), id);
    }

    @Transactional
    public void reject(TenantId t, UUID id, UUID user, String note) {
        pending(t, id);
        jdbc.update("UPDATE property_approvals SET status = 'REJECTED', decided_by = ?, decided_at = NOW(), decision_note = ? WHERE id = ?", user, trim(note), id);
    }

    private static String trim(String s) { return s == null || s.isBlank() ? null : (s.trim().length() > 300 ? s.trim().substring(0, 300) : s.trim()); }

    // ── property scope ────────────────────────────────────────────────────────

    public List<UUID> scopeOf(TenantId t, UUID userId) {
        return jdbc.queryForList("SELECT property_id FROM property_user_scope WHERE tenant_id = ? AND user_id = ?", UUID.class, t.getValue(), userId);
    }

    @Transactional
    public List<UUID> setScope(TenantId t, UUID userId, List<UUID> propertyIds) {
        jdbc.update("DELETE FROM property_user_scope WHERE tenant_id = ? AND user_id = ?", t.getValue(), userId);
        for (UUID p : propertyIds == null ? List.<UUID>of() : propertyIds.stream().distinct().toList()) {
            Integer ok = jdbc.queryForObject("SELECT count(*) FROM properties WHERE id = ? AND tenant_id = ?", Integer.class, p, t.getValue());
            if (ok == null || ok == 0) throw new ResourceNotFoundException("Property", p.toString());
            jdbc.update("INSERT INTO property_user_scope (tenant_id, user_id, property_id) VALUES (?,?,?)", t.getValue(), userId, p);
        }
        return scopeOf(t, userId);
    }
}
