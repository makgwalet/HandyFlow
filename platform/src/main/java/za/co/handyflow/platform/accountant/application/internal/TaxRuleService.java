package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * Versioned tax rule sets. This records which rules the practice has proposed and which a named practitioner has
 * approved. The deadline engine still uses its built-in rules: they are shown as not approved until a set is.
 */
@Service
@RequiredArgsConstructor
public class TaxRuleService {

    public record Event(String action, String note, UUID actedBy, java.time.Instant actedAt) {}
    public record RuleSet(UUID id, String ruleKey, int version, String status, LocalDate effectiveFrom, String summary, String content,
                          UUID createdBy, String reviewerName, String reviewerRegistration, String legislativeReference,
                          LocalDate approvedOn, String rejectReason, boolean inForce, List<Event> history) {}
    public record Overview(String deadlinesState, String vatInvoiceState, boolean builtInDeadlinesApproved, List<RuleSet> sets) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, LocalDate today) {
        List<RuleSet> sets = load(tenantId.getValue(), today);
        return new Overview(stateFor(sets, "DEADLINES", today), stateFor(sets, "VAT_INVOICE", today), false, sets);
    }

    /** True when an approved set for this key is in force on the date. Used to gate features that rely on approved rules. */
    @Transactional(readOnly = true)
    public boolean approvedAndInForce(TenantId tenantId, String key, LocalDate date) {
        return TaxRuleRules.APPROVED.equals(stateFor(load(tenantId.getValue(), date), key, date));
    }

    @Transactional
    public RuleSet propose(TenantId tenantId, String key, LocalDate effectiveFrom, String summary, String content, UUID by, LocalDate today) {
        String problem = TaxRuleRules.proposeProblem(key, effectiveFrom, summary, content);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_TAX_RULES");
        UUID t = tenantId.getValue();
        Integer v = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM acc_tax_rule_sets WHERE tenant_id = ? AND rule_key = ?", Integer.class, t, key);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_tax_rule_sets (id, tenant_id, rule_key, version, effective_from, summary, content, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t, key, v, Date.valueOf(effectiveFrom), summary.trim(), content, by);
        event(t, id, "PROPOSED", null, by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet submit(TenantId tenantId, UUID id, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        if (!"DRAFT".equals(s.status())) throw new HandyFlowException("Only a draft can be submitted for approval.", HttpStatus.CONFLICT, "BAD_STATE");
        jdbc.update("UPDATE acc_tax_rule_sets SET status = 'SUBMITTED', submitted_at = now() WHERE id = ? AND tenant_id = ?", id, t);
        event(t, id, "SUBMITTED", null, by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet approve(TenantId tenantId, UUID id, String reviewerName, String registration, LocalDate approvedOn, String reference, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        String problem = TaxRuleRules.approvalProblem(s.status(), reviewerName, registration, approvedOn, reference, s.createdBy(), by, today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_APPROVAL");
        jdbc.update("""
                UPDATE acc_tax_rule_sets SET status = 'APPROVED', reviewer_name = ?, reviewer_registration = ?, approved_on = ?,
                       legislative_reference = ?, decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ?""",
                reviewerName.trim(), registration.trim(), Date.valueOf(approvedOn), reference.trim(), by, id, t);
        event(t, id, "APPROVED", reviewerName.trim(), by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet reject(TenantId tenantId, UUID id, String reason, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        if (!"SUBMITTED".equals(s.status())) throw new HandyFlowException("Only a submitted rule set can be rejected.", HttpStatus.CONFLICT, "BAD_STATE");
        if (reason == null || reason.isBlank()) throw new HandyFlowException("Give the reason the rules were rejected.", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        jdbc.update("UPDATE acc_tax_rule_sets SET status = 'REJECTED', reject_reason = ?, decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ?",
                reason.trim(), by, id, t);
        event(t, id, "REJECTED", reason.trim(), by);
        return get(t, id, today);
    }

    private String stateFor(List<RuleSet> sets, String key, LocalDate today) {
        return TaxRuleRules.state(sets.stream().filter(r -> r.ruleKey().equals(key))
                .map(r -> new TaxRuleRules.Set_(r.id(), r.version(), r.status(), r.effectiveFrom())).toList(), today);
    }

    private RuleSet get(UUID tenant, UUID id, LocalDate today) {
        return load(tenant, today).stream().filter(r -> r.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tax rule set", id.toString()));
    }

    private List<RuleSet> load(UUID tenant, LocalDate today) {
        Map<UUID, List<Event>> events = new HashMap<>();
        jdbc.query("SELECT rule_set_id, action, note, acted_by, acted_at FROM acc_tax_rule_events WHERE tenant_id = ? ORDER BY acted_at", rs -> {
            events.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                    .add(new Event(rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getTimestamp(5).toInstant()));
        }, tenant);
        List<RuleSet> out = new ArrayList<>();
        jdbc.query("""
                SELECT id, rule_key, version, status, effective_from, summary, content, created_by, reviewer_name, reviewer_registration,
                       legislative_reference, approved_on, reject_reason
                  FROM acc_tax_rule_sets WHERE tenant_id = ? ORDER BY rule_key, version DESC""", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            Date approved = rs.getDate(12);
            out.add(new RuleSet(id, rs.getString(2), rs.getInt(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7),
                    rs.getObject(8, UUID.class), rs.getString(9), rs.getString(10), rs.getString(11), approved == null ? null : approved.toLocalDate(),
                    rs.getString(13), false, events.getOrDefault(id, List.of())));
        }, tenant);
        // mark which approved set is in force per key
        Map<String, UUID> inForce = new HashMap<>();
        for (String key : TaxRuleRules.KEYS) {
            var active = TaxRuleRules.activeOn(out.stream().filter(r -> r.ruleKey().equals(key))
                    .map(r -> new TaxRuleRules.Set_(r.id(), r.version(), r.status(), r.effectiveFrom())).toList(), today);
            if (active != null) inForce.put(key, active.id());
        }
        return out.stream().map(r -> new RuleSet(r.id(), r.ruleKey(), r.version(), r.status(), r.effectiveFrom(), r.summary(), r.content(), r.createdBy(),
                r.reviewerName(), r.reviewerRegistration(), r.legislativeReference(), r.approvedOn(), r.rejectReason(),
                r.id().equals(inForce.get(r.ruleKey())), r.history())).toList();
    }

    private void event(UUID tenant, UUID id, String action, String note, UUID by) {
        jdbc.update("INSERT INTO acc_tax_rule_events (tenant_id, rule_set_id, action, note, acted_by) VALUES (?,?,?,?,?)", tenant, id, action, note, by);
    }
}
