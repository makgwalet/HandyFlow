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
        String sql = "SELECT e.id, e.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", e.insurer_id AS \"insurerId\", "
                + "i.name AS \"insurerName\", e.term_start AS \"termStart\", e.term_end AS \"termEnd\", e.premium, "
                + "e.rate_pct AS \"ratePct\", e.rate_source AS \"rateSource\", e.amount, e.status, "
                + "COALESCE((SELECT SUM(l.amount) FROM insbrok_statement_lines l WHERE l.tenant_id = e.tenant_id AND l.expected_id = e.id), 0) AS received "
                + "FROM insbrok_expected_commissions e JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                + "JOIN insbrok_insurers i ON i.id = e.insurer_id AND i.tenant_id = e.tenant_id WHERE e.tenant_id = ? "
                + (insurerId == null ? "" : "AND e.insurer_id = ? ") + "ORDER BY e.created_at DESC LIMIT 500";
        return insurerId == null ? jdbc.queryForList(sql, tenantId.getValue()) : jdbc.queryForList(sql, tenantId.getValue(), insurerId);
    }
}
