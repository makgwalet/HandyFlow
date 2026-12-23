package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeRow;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Income as recorded, over a date range: commission matched on insurer statements, commission paid on client commission invoices, client fees,
 * clawbacks, and expected commission against what was matched to it. It only adds up amounts already recorded. Nothing here records outgoings,
 * so there is no net-result figure, nothing is posted, and it is not a ledger. It covers every client, so it is for admins and see-all holders only.
 */
@Service
@RequiredArgsConstructor
public class InsBrokIncomeService {

    private final JdbcTemplate jdbc;
    private final InsBrokPolicySplitService splits;

    @Transactional(readOnly = true)
    public Map<String, Object> report(TenantId tenantId, LocalDate from, LocalDate to) {
        InsBrokAccessService.requireSeesEverything("The income report is for admins and people who can see every client.");
        InsBrokRules.requireIncomeRange(from, to);
        List<InsBrokRules.PolicyFact> policyFacts = facts(tenantId, from, to);
        List<IncomeFact> facts = policyFacts.stream().map(InsBrokRules.PolicyFact::fact).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from);
        out.put("to", to);
        out.put("totals", InsBrokRules.incomeTotals(facts));
        out.put("byClient", named(tenantId, InsBrokRules.incomeRollup(facts, "CLIENT"), "insbrok_clients", "client_name"));
        out.put("byInsurer", named(tenantId, InsBrokRules.incomeRollup(facts, "INSURER"), "insbrok_insurers", "name"));
        out.put("byBranch", named(tenantId, InsBrokRules.incomeRollupByBranch(facts, clientBranches(tenantId)), "insbrok_client_labels", "name"));
        // A policy with a split is shared between its advisers, using the split in force on each line's own date; every other fact goes to the client's adviser. The totals do not change.
        out.put("byAdviser", named(tenantId, InsBrokRules.incomeRollup(InsBrokRules.adviserFactsDated(policyFacts, splits.allByPolicy(tenantId), LocalDate.now()), "ADVISER"), null, null));
        return out;
    }

    /** The branch of each client that has one, for this company only. */
    private Map<UUID, UUID> clientBranches(TenantId tenantId) {
        Map<UUID, UUID> m = new HashMap<>();
        jdbc.query("SELECT id, branch_label_id FROM insbrok_clients WHERE tenant_id = ? AND branch_label_id IS NOT NULL",
                rs -> { m.put((UUID) rs.getObject("id"), (UUID) rs.getObject("branch_label_id")); }, tenantId.getValue());
        return m;
    }

    private List<InsBrokRules.PolicyFact> facts(TenantId tenantId, LocalDate from, LocalDate to) {
        Object t = tenantId.getValue();
        Date f = Date.valueOf(from), e = Date.valueOf(to);
        String chain = "JOIN insbrok_policies p ON p.id = %s AND p.tenant_id = %s JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id ";
        String sql =
                // commission the insurer paid, matched to a policy, by statement date (a charge-back line reduces it)
                "SELECT p.client_id, e.insurer_id, c.adviser_user_id AS adviser_id, p.id AS policy_id, 'INSURER_COMMISSION' AS kind, SUM(l.amount) AS amount, s.statement_date AS fact_date FROM insbrok_statement_lines l "
                        + "JOIN insbrok_statements s ON s.id = l.statement_id AND s.tenant_id = l.tenant_id JOIN insbrok_expected_commissions e ON e.id = l.expected_id AND e.tenant_id = l.tenant_id "
                        + String.format(chain, "e.policy_id", "e.tenant_id") + "WHERE l.tenant_id = ? AND s.statement_date BETWEEN ? AND ? GROUP BY 1, 2, 3, 4, 7 "
                        + "UNION ALL "
                        // statement lines not matched to any policy yet
                        + "SELECT CAST(NULL AS uuid), s.insurer_id, CAST(NULL AS uuid), CAST(NULL AS uuid), 'INSURER_UNMATCHED', SUM(l.amount), CAST(NULL AS date) FROM insbrok_statement_lines l "
                        + "JOIN insbrok_statements s ON s.id = l.statement_id AND s.tenant_id = l.tenant_id WHERE l.tenant_id = ? AND l.expected_id IS NULL AND s.statement_date BETWEEN ? AND ? GROUP BY 2 "
                        + "UNION ALL "
                        // commission clients paid on commission invoices, by the day the payment was recorded
                        + "SELECT i.client_id, p.insurer_id, c.adviser_user_id, p.id, 'CLIENT_COMMISSION_PAID', SUM(pay.amount), CAST(pay.recorded_at AS date) FROM insbrok_commission_payments pay "
                        + "JOIN insbrok_commission_invoices i ON i.id = pay.invoice_id AND i.tenant_id = pay.tenant_id "
                        + "JOIN insbrok_policies p ON p.id = i.policy_id AND p.tenant_id = i.tenant_id JOIN insbrok_clients c ON c.id = i.client_id AND c.tenant_id = i.tenant_id "
                        + "WHERE pay.tenant_id = ? AND CAST(pay.recorded_at AS date) BETWEEN ? AND ? GROUP BY 1, 2, 3, 4, 7 "
                        + "UNION ALL "
                        // client fees: charged and waived by the day charged, paid by the day paid
                        + feeSelect("FEE_CHARGED", "fe.charged_on BETWEEN ? AND ?", "fe.charged_on")
                        + "UNION ALL " + feeSelect("FEE_PAID", "fe.status = 'PAID' AND fe.paid_on BETWEEN ? AND ?", "fe.paid_on")
                        + "UNION ALL " + feeSelect("FEE_WAIVED", "fe.status = 'WAIVED' AND fe.charged_on BETWEEN ? AND ?", "fe.charged_on")
                        + "UNION ALL "
                        // clawbacks still in force, by the day they were recorded
                        + "SELECT p.client_id, e.insurer_id, c.adviser_user_id, p.id, 'CLAWBACK', SUM(cb.amount), CAST(cb.created_at AS date) FROM insbrok_clawbacks cb "
                        + "JOIN insbrok_expected_commissions e ON e.id = cb.expected_id AND e.tenant_id = cb.tenant_id " + String.format(chain, "e.policy_id", "e.tenant_id")
                        + "WHERE cb.tenant_id = ? AND cb.status = 'ACTIVE' AND CAST(cb.created_at AS date) BETWEEN ? AND ? GROUP BY 1, 2, 3, 4, 7 "
                        + "UNION ALL "
                        // expected commission with a term starting in the range, and what has been matched to those same records
                        + "SELECT p.client_id, e.insurer_id, c.adviser_user_id, p.id, 'EXPECTED', SUM(e.amount), COALESCE(e.term_start, CAST(e.created_at AS date)) FROM insbrok_expected_commissions e " + String.format(chain, "e.policy_id", "e.tenant_id")
                        + "WHERE e.tenant_id = ? AND e.status = 'EXPECTED' AND COALESCE(e.term_start, CAST(e.created_at AS date)) BETWEEN ? AND ? GROUP BY 1, 2, 3, 4, 7 "
                        + "UNION ALL "
                        + "SELECT p.client_id, e.insurer_id, c.adviser_user_id, p.id, 'EXPECTED_RECEIVED', SUM(l.amount), COALESCE(e.term_start, CAST(e.created_at AS date)) FROM insbrok_statement_lines l "
                        + "JOIN insbrok_expected_commissions e ON e.id = l.expected_id AND e.tenant_id = l.tenant_id " + String.format(chain, "e.policy_id", "e.tenant_id")
                        + "WHERE l.tenant_id = ? AND e.status = 'EXPECTED' AND COALESCE(e.term_start, CAST(e.created_at AS date)) BETWEEN ? AND ? GROUP BY 1, 2, 3, 4, 7";
        Object[] args = new Object[9 * 3];
        for (int i = 0; i < 9; i++) { args[i * 3] = t; args[i * 3 + 1] = f; args[i * 3 + 2] = e; }
        List<InsBrokRules.PolicyFact> out = new ArrayList<>();
        jdbc.query(sql, rs -> {
            BigDecimal amount = rs.getBigDecimal("amount");
            if (amount != null) out.add(new InsBrokRules.PolicyFact(new IncomeFact((UUID) rs.getObject("client_id"), (UUID) rs.getObject("insurer_id"), (UUID) rs.getObject("adviser_id"),
                    rs.getString("kind"), amount), (UUID) rs.getObject("policy_id"), rs.getObject("fact_date", LocalDate.class)));
        }, args);
        return out;
    }

    /** The recorded facts over a range, each with its policy, for the adviser statement. The caller checks who may see them. */
    List<InsBrokRules.PolicyFact> factsInRange(TenantId tenantId, LocalDate from, LocalDate to) { return facts(tenantId, from, to); }

    /** Fees by client; the insurer is the one on the linked policy, or none. */
    private static String feeSelect(String kind, String where, String dateColumn) {
        return "SELECT fe.client_id, p.insurer_id, c.adviser_user_id, fe.policy_id, '" + kind + "', SUM(fe.amount), " + dateColumn + " FROM insbrok_client_fees fe "
                + "JOIN insbrok_clients c ON c.id = fe.client_id AND c.tenant_id = fe.tenant_id LEFT JOIN insbrok_policies p ON p.id = fe.policy_id AND p.tenant_id = fe.tenant_id "
                + "WHERE fe.tenant_id = ? AND " + where + " GROUP BY 1, 2, 3, 4, 7 ";
    }

    private List<Map<String, Object>> named(TenantId tenantId, List<IncomeRow> rows, String table, String nameColumn) {
        Map<UUID, String> names = new HashMap<>();
        if (table != null && !rows.isEmpty()) {
            jdbc.query("SELECT id, " + nameColumn + " AS name FROM " + table + " WHERE tenant_id = ?",
                    rs -> { names.put((UUID) rs.getObject("id"), rs.getString("name")); }, tenantId.getValue());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (IncomeRow r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.key());
            m.put("name", r.key() == null ? null : names.get(r.key()));
            m.put("totals", r.totals());
            m.put("notYetReceived", InsBrokRules.notYetReceived(r.totals()));
            out.add(m);
        }
        return out;
    }
}
