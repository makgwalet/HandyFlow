package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokPolicy;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the insurer is expected to pay for each policy term: premium times the rate (policy override, then the insurer agreement,
 * then the client default). A record only. It posts nothing to accounting and raises no invoice; matching it against an insurer
 * statement comes later.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsBrokExpectedCommissionService {

    private final JdbcTemplate jdbc;
    private final InsBrokCommissionAgreementService agreementService;
    private final InsBrokClientService clientService;
    private final InsBrokHistoryService history;
    private final InsBrokAccessService access;

    /** Records the expectation for an activated policy term once. If no rate can be found, nothing is recorded and that is logged. */
    @Transactional
    public void recordForPolicy(TenantId tenantId, InsBrokPolicy policy) {
        InsBrokClient client = clientService.findActive(tenantId, policy.getClientId());
        LocalDate on = policy.getStartDate() != null ? policy.getStartDate() : LocalDate.now();
        BigDecimal agreement = agreementService.rateFor(tenantId, policy.getInsurerId(), policy.getLineOfBusiness(), on);
        InsBrokRules.ResolvedRate rate = InsBrokRules.resolveExpectedRate(policy.getCommissionRatePct(), agreement,
                client.getDefaultCommissionRatePct());
        if (rate == null) {
            log.warn("[InsuranceBrokerage] No commission rate for expected commission tenant={} policy={}", tenantId.getValue(), policy.getId());
            return;
        }
        BigDecimal premium = policy.getPremiumAmount() == null ? BigDecimal.ZERO : policy.getPremiumAmount();
        jdbc.update("INSERT INTO insbrok_expected_commissions (id, tenant_id, policy_id, insurer_id, term_start, term_end, premium, "
                + "rate_pct, rate_source, amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (tenant_id, policy_id) DO NOTHING",
                UUID.randomUUID(), tenantId.getValue(), policy.getId(), policy.getInsurerId(),
                policy.getStartDate() == null ? null : Date.valueOf(policy.getStartDate()),
                policy.getExpiryDate() == null ? null : Date.valueOf(policy.getExpiryDate()),
                premium, rate.ratePct(), rate.source(), InsBrokRules.expectedAmount(premium, rate.ratePct()));
    }

    /** A cancelled policy no longer expects commission. The row stays, marked VOID. */
    @Transactional
    public void voidForPolicy(TenantId tenantId, UUID policyId) {
        jdbc.update("UPDATE insbrok_expected_commissions SET status = 'VOID' WHERE tenant_id = ? AND policy_id = ? AND status = 'EXPECTED'",
                tenantId.getValue(), policyId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, UUID insurerId) {
        List<Object> args = new java.util.ArrayList<>(List.of(tenantId.getValue()));
        if (insurerId != null) args.add(insurerId);
        List<Object> scopeArgs = new java.util.ArrayList<>();
        String scope = access.clientScope(tenantId, "c", scopeArgs);
        if (!scope.isEmpty()) { args.add(tenantId.getValue()); args.addAll(scopeArgs); }
        String sql = "SELECT e.id, e.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", e.insurer_id AS \"insurerId\", "
                + "i.name AS \"insurerName\", e.term_start AS \"termStart\", e.term_end AS \"termEnd\", e.premium, "
                + "e.rate_pct AS \"ratePct\", e.rate_source AS \"rateSource\", e.amount, e.status, p.status AS \"policyStatus\", "
                + "COALESCE((SELECT SUM(l.amount) FROM insbrok_statement_lines l WHERE l.tenant_id = e.tenant_id AND l.expected_id = e.id), 0) AS received, "
                + "COALESCE((SELECT SUM(c.amount) FROM insbrok_clawbacks c WHERE c.tenant_id = e.tenant_id AND c.expected_id = e.id AND c.status = 'ACTIVE'), 0) AS \"clawedBack\" "
                + "FROM insbrok_expected_commissions e JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                + "JOIN insbrok_insurers i ON i.id = e.insurer_id AND i.tenant_id = e.tenant_id WHERE e.tenant_id = ? "
                + (insurerId == null ? "" : "AND e.insurer_id = ? ") + (scope.isEmpty() ? "" : "AND p.client_id IN (SELECT c.id FROM insbrok_clients c WHERE c.tenant_id = ? " + scope + ") ")
                + "ORDER BY e.created_at DESC LIMIT 500";
        return jdbc.queryForList(sql, args.toArray());
    }

    /** Records commission the insurer takes back. Only for an open expected commission; the total cannot exceed what was expected. */
    @Transactional
    public UUID addClawback(TenantId tenantId, UUID expectedId, java.math.BigDecimal amount, String reason, UUID userId) {
        requireVisible(tenantId, expectedId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT e.amount, e.status, p.status AS policy_status FROM insbrok_expected_commissions e JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                        + "WHERE e.tenant_id = ? AND e.id = ?", tenantId.getValue(), expectedId);
        if (rows.isEmpty()) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("InsBrokExpectedCommission", expectedId.toString());
        if (!InsBrokRules.clawbackAllowed((String) rows.get(0).get("status"), (String) rows.get(0).get("policy_status"))) throw new IllegalStateException("This expected commission is void");
        java.math.BigDecimal already = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM insbrok_clawbacks WHERE tenant_id = ? AND expected_id = ? AND status = 'ACTIVE'",
                java.math.BigDecimal.class, tenantId.getValue(), expectedId);
        InsBrokRules.requireClawback(amount, reason, already, (java.math.BigDecimal) rows.get(0).get("amount"));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_clawbacks (id, tenant_id, expected_id, amount, reason, created_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), expectedId, amount, reason.trim(), userId);
        history.record(tenantId, "EXPECTED_COMMISSION", expectedId, "CLAWBACK_RECORDED", "Clawback of R" + amount + " recorded: " + reason.trim());
        return id;
    }

    /** Suggests a clawback for an open expected commission from the days left in the term. It only reads; staff accept or change the amount. */
    @Transactional(readOnly = true)
    public InsBrokRules.ClawbackProposal clawbackProposal(TenantId tenantId, UUID expectedId, LocalDate asOf) {
        requireVisible(tenantId, expectedId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT e.amount, e.status, e.term_start, e.term_end, p.status AS policy_status FROM insbrok_expected_commissions e "
                        + "JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id WHERE e.tenant_id = ? AND e.id = ?", tenantId.getValue(), expectedId);
        if (rows.isEmpty()) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("InsBrokExpectedCommission", expectedId.toString());
        Map<String, Object> r = rows.get(0);
        if (!InsBrokRules.clawbackAllowed((String) r.get("status"), (String) r.get("policy_status"))) throw new IllegalStateException("This expected commission is void");
        java.math.BigDecimal already = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM insbrok_clawbacks WHERE tenant_id = ? AND expected_id = ? AND status = 'ACTIVE'",
                java.math.BigDecimal.class, tenantId.getValue(), expectedId);
        java.sql.Date ts = (java.sql.Date) r.get("term_start"), te = (java.sql.Date) r.get("term_end");
        return InsBrokRules.clawbackProposal((java.math.BigDecimal) r.get("amount"), ts == null ? null : ts.toLocalDate(), te == null ? null : te.toLocalDate(),
                asOf != null ? asOf : za.co.handyflow.platform.shared.BusinessTime.sastToday(), already);
    }

    /** A clawback entered by mistake is withdrawn, not deleted, so the record shows it. */
    @Transactional
    public void withdrawClawback(TenantId tenantId, UUID clawbackId, UUID userId) {
        List<UUID> owner = jdbc.queryForList("SELECT expected_id FROM insbrok_clawbacks WHERE tenant_id = ? AND id = ?", UUID.class,
                tenantId.getValue(), clawbackId);
        if (!owner.isEmpty()) requireVisible(tenantId, owner.get(0));
        int n = jdbc.update("UPDATE insbrok_clawbacks SET status = 'WITHDRAWN', withdrawn_by = ?, withdrawn_at = now() "
                + "WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'", userId, tenantId.getValue(), clawbackId);
        if (n == 0) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("InsBrokClawback", clawbackId.toString());
        history.record(tenantId, "CLAWBACK", clawbackId, "WITHDRAWN", "Clawback withdrawn");
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> clawbacks(TenantId tenantId, UUID expectedId) {
        requireVisible(tenantId, expectedId);
        return jdbc.queryForList("SELECT id, amount, reason, status, created_at AS \"createdAt\" FROM insbrok_clawbacks "
                + "WHERE tenant_id = ? AND expected_id = ? ORDER BY created_at, id", tenantId.getValue(), expectedId);
    }

    /** Ids of commission invoices whose policy has since been cancelled or has lapsed, so staff can review them. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> invoicesToReview(TenantId tenantId) {
        List<Object> args = new java.util.ArrayList<>(List.of(tenantId.getValue()));
        List<Object> scopeArgs = new java.util.ArrayList<>();
        String scope = access.clientScope(tenantId, "c", scopeArgs);
        if (!scope.isEmpty()) { args.add(tenantId.getValue()); args.addAll(scopeArgs); }
        String sql = "SELECT i.id AS \"invoiceId\", p.status AS \"policyStatus\" FROM insbrok_commission_invoices i "
                + "JOIN insbrok_policies p ON p.id = i.policy_id AND p.tenant_id = i.tenant_id "
                + "WHERE i.tenant_id = ? AND p.status IN ('CANCELLED', 'LAPSED') "
                + (scope.isEmpty() ? "" : "AND i.client_id IN (SELECT c.id FROM insbrok_clients c WHERE c.tenant_id = ? " + scope + ") ")
                + "LIMIT 500";
        return jdbc.queryForList(sql, args.toArray());
    }

    /** "Not found" when the expected commission belongs to a client the person may not see. */
    private void requireVisible(TenantId tenantId, UUID expectedId) {
        List<UUID> clients = jdbc.queryForList("SELECT p.client_id FROM insbrok_expected_commissions e JOIN insbrok_policies p "
                + "ON p.id = e.policy_id AND p.tenant_id = e.tenant_id WHERE e.tenant_id = ? AND e.id = ?", UUID.class, tenantId.getValue(), expectedId);
        if (!clients.isEmpty()) access.requireClient(tenantId, clients.get(0));
    }
}
