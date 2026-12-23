package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.PolicyFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.StatementLine;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One adviser's share of the income recorded in a month, by policy, using the policy splits. It only adds up amounts already recorded: it is not a payslip or a
 * payout, nothing is posted, and clawbacks are shown beside commission, not taken off it. A person who sees every client may open any adviser's statement;
 * anyone else may open only their own, and then it names policies by number and insurer but never names a client.
 */
@Service
@RequiredArgsConstructor
public class InsBrokAdviserStatementService {

    private final JdbcTemplate jdbc;
    private final InsBrokIncomeService income;
    private final InsBrokPolicySplitService splits;

    @Transactional(readOnly = true)
    public Map<String, Object> statement(TenantId tenantId, String month, UUID adviserUserId) {
        InsBrokRules.requireMonth(month);
        boolean seesAll = InsBrokAccessService.seesEverything();
        UUID me = InsBrokAccessService.currentUser();
        UUID adviser = adviserUserId == null ? me : adviserUserId;
        if (adviser == null) throw new IllegalArgumentException("Choose an adviser.");
        if (!seesAll && !adviser.equals(me)) throw new AccessDeniedException("You can open your own statement only.");
        List<String> name = jdbc.queryForList("SELECT TRIM(CONCAT(first_name, ' ', last_name)) FROM users WHERE id = ? AND tenant_id = ?", String.class, adviser, tenantId.getValue());
        if (name.isEmpty()) throw new IllegalArgumentException("That person is not a user of this company.");

        LocalDate from = InsBrokRules.monthStart(month), to = InsBrokRules.monthEnd(month);
        List<PolicyFact> shares = InsBrokRules.adviserSharesDated(income.factsInRange(tenantId, from, to), splits.allByPolicy(tenantId), java.time.LocalDate.now());
        List<StatementLine> lines = InsBrokRules.statementLines(shares, adviser);

        Map<UUID, Map<String, Object>> policies = policyDetails(tenantId, lines, seesAll);
        List<Map<String, Object>> out = new ArrayList<>();
        for (StatementLine l : lines) {
            Map<String, Object> m = new LinkedHashMap<>();
            Map<String, Object> p = l.policyId() == null ? Map.of() : policies.getOrDefault(l.policyId(), Map.of());
            m.put("policyId", l.policyId());
            m.put("policyNumber", p.get("policyNumber"));
            m.put("insurer", p.get("insurer"));
            if (seesAll) m.put("client", p.get("client"));
            m.put("amounts", l.amounts());
            out.add(m);
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> (String) m.get("policyNumber"), Comparator.nullsLast(String::compareToIgnoreCase)));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("month", month);
        res.put("from", from);
        res.put("to", to);
        res.put("adviserUserId", adviser);
        res.put("adviserName", name.get(0));
        res.put("lines", out);
        res.put("totals", InsBrokRules.statementTotals(lines));
        return res;
    }

    /** Policy number, insurer and (for people who see every client) client name for the policies on the lines. Every query is for this company. */
    private Map<UUID, Map<String, Object>> policyDetails(TenantId tenantId, List<StatementLine> lines, boolean withClient) {
        List<UUID> ids = lines.stream().map(StatementLine::policyId).filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, Map<String, Object>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        args.addAll(ids);
        jdbc.query("SELECT p.id, p.policy_number, i.name AS insurer, c.client_name FROM insbrok_policies p "
                + "LEFT JOIN insbrok_insurers i ON i.id = p.insurer_id AND i.tenant_id = p.tenant_id "
                + "LEFT JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id "
                + "WHERE p.tenant_id = ? AND p.id IN (" + in + ")", rs -> {
            Map<String, Object> m = new HashMap<>();
            m.put("policyNumber", rs.getString("policy_number"));
            m.put("insurer", rs.getString("insurer"));
            if (withClient) m.put("client", rs.getString("client_name"));
            out.put((UUID) rs.getObject("id"), m);
        }, args.toArray());
        return out;
    }
}
