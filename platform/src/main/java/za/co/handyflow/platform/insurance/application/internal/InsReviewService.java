package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.PremiumRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.InsPremiumDtos.*;
import za.co.handyflow.platform.insurance.dto.UpdateInsPolicyRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

/** Yearly sum-insured review: is each policy's sum still close to what it would cost to replace? Recording a review can change the sum. */
@Service
@RequiredArgsConstructor
public class InsReviewService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final Set<String> SOURCES = Set.of("ESTIMATE", "VALUATION", "QUOTE", "INSURER");

    private final JdbcTemplate jdbc;
    private final InsPolicyRepository policies;
    private final InsPolicyService policyService;
    private final InsPolicyAudit audit;
    private final InsAccess access;
    private final InsApprovalService approvals;

    private static LocalDate today() { return LocalDate.now(SAST); }

    @Transactional(readOnly = true)
    public List<ReviewDueRow> due(TenantId t) {
        LocalDate today = today();
        InsAccess.Limit limit = access.limit(t, "p.line_of_business");
        List<Object> args = new java.util.ArrayList<>(List.of(t.getValue()));
        args.addAll(limit.args());
        List<ReviewDueRow> rows = jdbc.query("""
                SELECT p.id, p.policy_number, p.insurer_name, p.line_of_business, p.asset_reference, p.sum_insured, p.start_date,
                       r.reviewed_on, r.replacement_cost
                FROM ins_policies p
                LEFT JOIN LATERAL (SELECT reviewed_on, replacement_cost FROM ins_sum_reviews x WHERE x.tenant_id = p.tenant_id AND x.policy_id = p.id
                                   ORDER BY reviewed_on DESC, created_at DESC LIMIT 1) r ON TRUE
                WHERE p.tenant_id = ? AND p.status IN ('ACTIVE', 'LAPSED') AND p.sum_insured IS NOT NULL
                """ + limit.sql(), (rs, n) -> {
            LocalDate last = rs.getObject("reviewed_on", LocalDate.class);
            BigDecimal sum = rs.getBigDecimal("sum_insured"), repl = rs.getBigDecimal("replacement_cost");
            LocalDate dueOn = PremiumRules.reviewDue(last, rs.getObject("start_date", LocalDate.class));
            return new ReviewDueRow(rs.getObject("id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"), rs.getString("line_of_business"),
                    rs.getString("asset_reference"), sum, last, repl, dueOn, PremiumRules.reviewState(dueOn, today), PremiumRules.coverPercent(sum, repl), PremiumRules.underInsured(sum, repl));
        }, args.toArray());
        rows.sort(Comparator.comparing(ReviewDueRow::dueOn));
        return rows;
    }

    @Transactional(readOnly = true)
    public ReviewTotals totals(TenantId t) {
        List<ReviewDueRow> rows = due(t);
        return new ReviewTotals(rows.stream().filter(r -> "OVERDUE".equals(r.state())).count(), rows.stream().filter(r -> "DUE_SOON".equals(r.state())).count(),
                rows.stream().filter(ReviewDueRow::underInsured).count());
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> history(TenantId t, UUID policyId) {
        InsPolicy owned = policies.findActiveById(t, policyId).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", policyId.toString()));
        access.requireLine(t, owned.getLineOfBusiness());
        access.requirePolicyEntity(t, owned.getId());
        return jdbc.query("""
                SELECT id, reviewed_on, previous_sum, replacement_cost, new_sum, source, note, reviewer_name, created_at FROM ins_sum_reviews
                WHERE tenant_id = ? AND policy_id = ? ORDER BY reviewed_on DESC, created_at DESC
                """, (rs, n) -> {
            BigDecimal after = rs.getBigDecimal("new_sum") != null ? rs.getBigDecimal("new_sum") : rs.getBigDecimal("previous_sum");
            return new ReviewResponse(rs.getObject("id", UUID.class), rs.getObject("reviewed_on", LocalDate.class), rs.getBigDecimal("previous_sum"), rs.getBigDecimal("replacement_cost"),
                    rs.getBigDecimal("new_sum"), rs.getString("source"), rs.getString("note"), rs.getString("reviewer_name"), PremiumRules.coverPercent(after, rs.getBigDecimal("replacement_cost")),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant());
        }, t.getValue(), policyId);
    }

    /** Records the review. When a new sum is given and differs, the policy's sum insured is changed through the normal audited update. */
    @Transactional
    public ReviewResponse record(TenantId t, UUID policyId, ReviewRequest req) {
        InsPolicy p = policies.findActiveById(t, policyId).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", policyId.toString()));
        access.requireLine(t, p.getLineOfBusiness());
        access.requirePolicyEntity(t, p.getId());
        if (!List.of("ACTIVE", "LAPSED", "SCHEDULED").contains(p.getStatus())) throw new HandyFlowException("A " + p.getStatus() + " policy cannot be reviewed", HttpStatus.CONFLICT, "INSURANCE_REVIEW_STATE");
        String problem = PremiumRules.reviewProblem(req.reviewedOn(), req.replacementCost(), req.newSumInsured(), today());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_REVIEW_INVALID");
        String source = req.source() == null || req.source().isBlank() ? "ESTIMATE" : req.source();
        if (!SOURCES.contains(source)) throw new HandyFlowException("Source must be one of " + String.join(", ", new TreeSet<>(SOURCES)), HttpStatus.BAD_REQUEST, "INSURANCE_REVIEW_INVALID");
        BigDecimal previous = p.getSumInsured();
        boolean changes = req.newSumInsured() != null && (previous == null || req.newSumInsured().compareTo(previous) != 0);
        if (changes) {
            approvals.requireNotLowerWithoutApproval(t, previous, req.newSumInsured());
            policyService.update(t, policyId, new UpdateInsPolicyRequest(null, p.getAssetType(), p.getAssetReference(), req.newSumInsured(), null, null, p.getExcessAmount(),
                    p.getBrokerOrInsurerContact(), null, null, p.getNotes()));
        }
        UUID id = UUID.randomUUID(), who = null; String name = null;
        try { if (TenantContext.hasTenant()) { who = TenantContext.getCurrentUserId(); name = TenantContext.getCurrentUserName(); } } catch (RuntimeException ignored) { /* system */ }
        jdbc.update("INSERT INTO ins_sum_reviews (id, tenant_id, policy_id, reviewed_on, previous_sum, replacement_cost, new_sum, source, note, reviewer_id, reviewer_name) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), policyId, req.reviewedOn(), previous, req.replacementCost(), changes ? req.newSumInsured() : null, source,
                req.note() == null || req.note().isBlank() ? null : req.note().trim(), who, name);
        BigDecimal after = changes ? req.newSumInsured() : previous;
        audit.record(p, "SUM_REVIEW", "Sum insured reviewed against a replacement cost of R " + req.replacementCost().toPlainString() + (changes ? "; sum changed" : "; sum kept"), null, null);
        return history(t, policyId).stream().filter(r -> r.id().equals(id)).findFirst()
                .orElse(new ReviewResponse(id, req.reviewedOn(), previous, req.replacementCost(), changes ? req.newSumInsured() : null, source, req.note(), name, PremiumRules.coverPercent(after, req.replacementCost()), java.time.Instant.now()));
    }
}
