package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.ApprovalRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.CancelInsPolicyRequest;
import za.co.handyflow.platform.insurance.dto.InsApprovalDtos.*;
import za.co.handyflow.platform.insurance.dto.InsPolicyResponse;
import za.co.handyflow.platform.insurance.dto.UpdateInsPolicyRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Second-person approval of cancelling a policy and of lowering a sum insured. When the matching switch in Settings is on, the
 * change is not made; a request is kept instead, and another person with the approver permission makes it by approving.
 * Every query is tenant-scoped, and a person limited to some types of cover only sees requests for those.
 */
@Service
@RequiredArgsConstructor
public class InsApprovalService {

    static final String PERMISSION = "INSURANCE_CLAIM_SETTLE_APPROVE";

    private final JdbcTemplate jdbc;
    private final InsPolicyService policyService;
    private final InsSettingsService settings;
    private final InsAccess access;
    private final InsPolicyAudit audit;
    private final InsPolicyRepository policies;
    private final SeparationOfDutiesChecker separation;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_APPROVAL_INVALID"); }
    private static HandyFlowException conflict(String m) { return new HandyFlowException(m, HttpStatus.CONFLICT, "INSURANCE_APPROVAL_CONFLICT"); }
    private static String cut(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }

    private static UUID me() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static String myName() { try { return TenantContext.getCurrentUserName(); } catch (RuntimeException e) { return null; } }

    // ── asking ───────────────────────────────────────────────────────────────

    /** Saves the change, except that a lower sum insured is held for approval when that switch is on. */
    @Transactional
    public Outcome updateOrRequest(TenantId t, UUID id, UpdateInsPolicyRequest req) {
        InsPolicyResponse cur = policyService.get(t, id);
        InsSettingsService.Settings s = settings.get(t);
        if (!s.approveLowerSum() || !ApprovalRules.lowersSum(cur.sumInsured(), req.sumInsured())) {
            return new Outcome(policyService.update(t, id, req), false, "Policy updated");
        }
        String problem = ApprovalRules.requestProblem(ApprovalRules.LOWER_SUM, null, cur.sumInsured(), req.sumInsured());
        if (problem != null) throw bad(problem);
        requireNoOpenRequest(t, id, ApprovalRules.LOWER_SUM);
        UpdateInsPolicyRequest rest = new UpdateInsPolicyRequest(req.insurerName(), req.assetType(), req.assetReference(), cur.sumInsured(), req.premiumAmount(),
                req.premiumFrequency(), req.excessAmount(), req.brokerOrInsurerContact(), req.startDate(), req.expiryDate(), req.notes());
        InsPolicyResponse saved = policyService.update(t, id, rest);
        insert(t, cur, ApprovalRules.LOWER_SUM, cur.sumInsured(), req.sumInsured(), null, null);
        return new Outcome(saved, true, "Saved. The lower sum insured is waiting for approval; everything else was changed.");
    }

    /** Cancels the policy, or asks for it to be cancelled when that switch is on. */
    @Transactional
    public Outcome cancelOrRequest(TenantId t, UUID id, CancelInsPolicyRequest req) {
        InsPolicyResponse cur = policyService.get(t, id);
        InsSettingsService.Settings s = settings.get(t);
        if (!s.approveCancel()) return new Outcome(policyService.cancel(t, id, req), false, "Policy cancelled");
        String problem = ApprovalRules.requestProblem(ApprovalRules.CANCEL, req.reason(), null, null);
        if (problem != null) throw bad(problem);
        if (!List.of("SCHEDULED", "ACTIVE", "LAPSED").contains(cur.status())) throw conflict("Only a scheduled, active or lapsed policy can be cancelled (this one is " + cur.status() + ")");
        requireNoOpenRequest(t, id, ApprovalRules.CANCEL);
        insert(t, cur, ApprovalRules.CANCEL, null, null, req.cancelledDate(), req.reason().trim());
        return new Outcome(cur, true, "Sent for approval. The policy stays as it is until a second person approves.");
    }

    /** Used by the yearly review: a lower sum cannot slip past the approval by being recorded there. */
    @Transactional(readOnly = true)
    public void requireNotLowerWithoutApproval(TenantId t, BigDecimal current, BigDecimal proposed) {
        if (settings.get(t).approveLowerSum() && ApprovalRules.lowersSum(current, proposed)) {
            throw conflict("Lowering the sum insured needs a second person's approval. Use Edit on the policy to ask for it.");
        }
    }

    private void requireNoOpenRequest(TenantId t, UUID policyId, String kind) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ins_approvals WHERE tenant_id = ? AND policy_id = ? AND kind = ? AND status = 'PENDING'", Integer.class, t.getValue(), policyId, kind);
        if (n != null && n > 0) throw conflict("There is already a request like this waiting for approval for this policy");
    }

    private void insert(TenantId t, InsPolicyResponse p, String kind, BigDecimal base, BigDecimal newSum, LocalDate cancelledDate, String reason) {
        try {
            jdbc.update("INSERT INTO ins_approvals (id, tenant_id, policy_id, line_of_business, kind, base_sum, new_sum, cancelled_date, reason, requested_by, requested_name) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), p.id(), p.lineOfBusiness(), kind, base, newSum, cancelledDate, cut(reason, 500), me(), myName());
        } catch (DuplicateKeyException e) {
            throw conflict("There is already a request like this waiting for approval for this policy");
        }
        policies.findActiveById(t, p.id()).ifPresent(pol -> audit.record(pol, "APPROVAL_ASKED", cut("Asked for approval: " + ApprovalRules.summary(kind, base, newSum), 500), null, null));
    }

    // ── reading ──────────────────────────────────────────────────────────────

    private static final String SELECT = """
            SELECT a.id, a.policy_id, p.policy_number, p.insurer_name, a.line_of_business, p.asset_reference, a.kind, a.status, a.base_sum, a.new_sum, a.cancelled_date,
                   a.reason, a.requested_by, a.requested_name, a.requested_at, a.decided_name, a.decided_at, a.decision_note
            FROM ins_approvals a JOIN ins_policies p ON p.tenant_id = a.tenant_id AND p.id = a.policy_id
            """;

    private ApprovalResponse map(java.sql.ResultSet rs, boolean approver, long others) throws java.sql.SQLException {
        UUID by = rs.getObject("requested_by", UUID.class);
        UUID me = me();
        boolean mine = by != null && by.equals(me);
        String status = rs.getString("status");
        boolean canDecide = approver && ApprovalRules.PENDING.equals(status) && (!mine || others == 0);
        String kind = rs.getString("kind");
        BigDecimal base = rs.getBigDecimal("base_sum"), news = rs.getBigDecimal("new_sum");
        java.sql.Timestamp decided = rs.getTimestamp("decided_at");
        return new ApprovalResponse(rs.getObject("id", UUID.class), rs.getObject("policy_id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"),
                rs.getString("line_of_business"), rs.getString("asset_reference"), kind, status, ApprovalRules.summary(kind, base, news), base, news,
                rs.getObject("cancelled_date", LocalDate.class), rs.getString("reason"), rs.getString("requested_name"), rs.getTimestamp("requested_at").toInstant(),
                rs.getString("decided_name"), decided == null ? null : decided.toInstant(), rs.getString("decision_note"), mine, canDecide);
    }

    @Transactional(readOnly = true)
    public List<ApprovalResponse> list(TenantId t, String status) {
        InsAccess.Limit limit = access.limit(t, "a.line_of_business");
        List<Object> args = new ArrayList<>(List.of(t.getValue()));
        String filter;
        if (status == null || status.isBlank() || "PENDING".equalsIgnoreCase(status)) filter = " AND a.status = 'PENDING' ";
        else if ("HISTORY".equalsIgnoreCase(status)) filter = " AND a.status <> 'PENDING' ";
        else throw bad("Status must be PENDING or HISTORY");
        args.addAll(limit.args());
        boolean approver = access.has(PERMISSION, "INSURANCE_ADMIN");
        UUID me = me();
        long others = approver && me != null ? separation.otherHolders(t, PERMISSION, me) : 0;
        return jdbc.query(SELECT + " WHERE a.tenant_id = ? " + filter + limit.sql() + " ORDER BY a.requested_at DESC LIMIT 200", (rs, n) -> map(rs, approver, others), args.toArray());
    }

    @Transactional(readOnly = true)
    public Totals totals(TenantId t) {
        InsAccess.Limit limit = access.limit(t, "a.line_of_business");
        List<Object> args = new ArrayList<>(List.of(t.getValue()));
        args.addAll(limit.args());
        UUID me = me();
        List<Object> args2 = new ArrayList<>(args);
        args2.add(me);
        Long pending = jdbc.queryForObject("SELECT count(*) FROM ins_approvals a WHERE a.tenant_id = ? AND a.status = 'PENDING' " + limit.sql(), Long.class, args.toArray());
        Long others = jdbc.queryForObject("SELECT count(*) FROM ins_approvals a WHERE a.tenant_id = ? AND a.status = 'PENDING' " + limit.sql() + " AND a.requested_by IS DISTINCT FROM ?", Long.class, args2.toArray());
        return new Totals(pending == null ? 0 : pending, others == null ? 0 : others);
    }

    private ApprovalResponse load(TenantId t, UUID id) {
        ApprovalResponse r = jdbc.query(SELECT + " WHERE a.tenant_id = ? AND a.id = ?", rs -> rs.next() ? map(rs, true, 0) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsApproval", id.toString());
        access.requireLine(t, r.lineOfBusiness());
        access.requirePolicyEntity(t, r.policyId());
        return r;
    }

    // ── deciding ─────────────────────────────────────────────────────────────

    @Transactional
    public ApprovalResponse approve(TenantId t, UUID id, String note) {
        ApprovalResponse r = load(t, id);
        String closed = ApprovalRules.decisionProblem(r.status());
        if (closed != null) throw conflict(closed);
        UUID actor = me();
        UUID asker = jdbc.queryForObject("SELECT requested_by FROM ins_approvals WHERE tenant_id = ? AND id = ?", UUID.class, t.getValue(), id);
        separation.require(t, PERMISSION, asker, actor, "You asked for this change, so someone else must approve it.", "INSURANCE_APPROVAL", id, "approved own request: " + r.summary());
        try {
            if (ApprovalRules.CANCEL.equals(r.kind())) {
                policyService.cancel(t, r.policyId(), new CancelInsPolicyRequest(r.cancelledDate(), r.reason()));
            } else {
                InsPolicyResponse cur = policyService.get(t, r.policyId());
                if (cur.sumInsured() == null || r.baseSum() == null || cur.sumInsured().compareTo(r.baseSum()) != 0) {
                    throw conflict("The sum insured has changed since this was asked. Refuse this request and ask again.");
                }
                policyService.update(t, r.policyId(), new UpdateInsPolicyRequest(cur.insurerName(), cur.assetType(), cur.assetReference(), r.newSum(), cur.premiumAmount(),
                        cur.premiumFrequency(), cur.excessAmount(), cur.brokerOrInsurerContact(), cur.startDate(), cur.expiryDate(), cur.notes()));
            }
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw conflict(e.getMessage());
        }
        jdbc.update("UPDATE ins_approvals SET status = 'APPROVED', decided_by = ?, decided_name = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                actor, myName(), cut(blankToNull(note), 500), t.getValue(), id);
        policies.findActiveById(t, r.policyId()).ifPresent(pol -> audit.record(pol, "APPROVAL_GIVEN",
                cut("Approved: " + r.summary() + " (asked by " + r.requestedName() + ")", 500), null, null));
        return load(t, id);
    }

    @Transactional
    public ApprovalResponse reject(TenantId t, UUID id, String note) {
        ApprovalResponse r = load(t, id);
        String closed = ApprovalRules.decisionProblem(r.status());
        if (closed != null) throw conflict(closed);
        String problem = ApprovalRules.rejectProblem(note);
        if (problem != null) throw bad(problem);
        jdbc.update("UPDATE ins_approvals SET status = 'REJECTED', decided_by = ?, decided_name = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                me(), myName(), cut(note.trim(), 500), t.getValue(), id);
        policies.findActiveById(t, r.policyId()).ifPresent(pol -> audit.record(pol, "APPROVAL_REFUSED",
                cut("Refused: " + r.summary() + " (" + note.trim() + ")", 500), null, null));
        return load(t, id);
    }

    /** The person who asked can take the request back. */
    @Transactional
    public ApprovalResponse withdraw(TenantId t, UUID id) {
        ApprovalResponse r = load(t, id);
        String closed = ApprovalRules.decisionProblem(r.status());
        if (closed != null) throw conflict(closed);
        if (!r.mine()) throw new HandyFlowException("Only the person who asked can withdraw this request.", HttpStatus.FORBIDDEN, "INSURANCE_APPROVAL_NOT_YOURS");
        jdbc.update("UPDATE ins_approvals SET status = 'WITHDRAWN', decided_by = ?, decided_name = ?, decided_at = now() WHERE tenant_id = ? AND id = ?", me(), myName(), t.getValue(), id);
        return load(t, id);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
