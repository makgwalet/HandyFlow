package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.hr.domain.model.PayRunWorkflowRules;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Codes;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Plan;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Totals;
import za.co.handyflow.platform.hr.dto.PayrollJournalDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Posting a finalised pay run to Accounting as one journal. Off until the company turns it on and chooses an account for every line it needs.
 * A person presses the button; a run is posted once, and a repeated press returns the journal already made. Nothing here edits a pay run.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollJournalService {

    static final String NOTE = "Choose the account for each line from your own chart of accounts. The journal is posted when a person presses \"Post to Accounting\" on a finalised pay run, "
            + "once per run. It holds earnings, the employer's UIF and SDL, what is owed to SARS and others, and net pay; non-cash benefits are not in it. "
            + "Which accounts are right for your books is a question for your accountant.";

    static final String CENTRE_NOTE = "A cost centre with its own accounts gets its own salaries and employer cost lines in the journal; a blank account uses the company account for that line. "
            + "Cost centres with no accounts here stay in the company lines. A run already posted is never changed. The cost centre of each person is the one kept with the pay run.";

    private final JdbcTemplate jdbc;
    /** Optional so the module still starts, and older constructions still work, where Accounting is not available. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    AccountingFacade accounting;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    za.co.handyflow.platform.billing.Seams seams;

    private static Codes codes(PayrollJournalDtos.Codes c) {
        return c == null ? Codes.NONE : new Codes(clean(c.salaries()), clean(c.employerCost()), clean(c.paye()), clean(c.uif()), clean(c.sdl()),
                clean(c.netPay()), clean(c.deductions()), clean(c.eti()));
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static PayrollJournalDtos.Codes dto(Codes c) {
        return new PayrollJournalDtos.Codes(c.salaries(), c.employerCost(), c.paye(), c.uif(), c.sdl(), c.netPay(), c.deductions(), c.eti());
    }

    @Transactional(readOnly = true)
    public PayrollJournalDtos.Settings settings(TenantId tenantId) {
        List<PayrollJournalDtos.Settings> l = jdbc.query("SELECT * FROM hr_gl_settings WHERE tenant_id = ?", (rs, i) -> new PayrollJournalDtos.Settings(
                rs.getBoolean("enabled"), new PayrollJournalDtos.Codes(rs.getString("salaries_code"), rs.getString("employer_cost_code"), rs.getString("paye_code"),
                rs.getString("uif_code"), rs.getString("sdl_code"), rs.getString("net_pay_code"), rs.getString("deductions_code"), rs.getString("eti_code")),
                rs.getTimestamp("set_at").toInstant(), NOTE), tenantId.getValue());
        return l.isEmpty() ? new PayrollJournalDtos.Settings(false, dto(Codes.NONE), null, NOTE) : l.get(0);
    }

    private static String text(boolean enabled, Codes c) {
        return "enabled " + enabled + "; salaries " + c.salaries() + ", employer cost " + c.employerCost() + ", PAYE " + c.paye() + ", UIF " + c.uif()
                + ", SDL " + c.sdl() + ", net pay " + c.netPay() + ", deductions " + c.deductions() + ", ETI " + c.eti();
    }

    @Transactional
    public PayrollJournalDtos.Settings save(TenantId tenantId, PayrollJournalDtos.SetSettings req, UUID actor) {
        Codes c = codes(req.codes());
        for (String code : new String[]{c.salaries(), c.employerCost(), c.paye(), c.uif(), c.sdl(), c.netPay(), c.deductions(), c.eti()}) {
            String p = PayrollJournalRules.codeProblem(code);
            if (p != null) throw new IllegalArgumentException(p);
        }
        String why = PayrollJournalRules.reasonProblem(req.reason());
        if (why != null) throw new IllegalArgumentException(why);
        PayrollJournalDtos.Settings before = settings(tenantId);
        boolean enabled = req.enabled() == null ? before.enabled() : req.enabled();
        jdbc.update("""
                INSERT INTO hr_gl_settings (tenant_id, enabled, salaries_code, employer_cost_code, paye_code, uif_code, sdl_code, net_pay_code, deductions_code, eti_code, set_by, set_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, salaries_code = EXCLUDED.salaries_code, employer_cost_code = EXCLUDED.employer_cost_code,
                    paye_code = EXCLUDED.paye_code, uif_code = EXCLUDED.uif_code, sdl_code = EXCLUDED.sdl_code, net_pay_code = EXCLUDED.net_pay_code,
                    deductions_code = EXCLUDED.deductions_code, eti_code = EXCLUDED.eti_code, set_by = EXCLUDED.set_by, set_at = NOW()""",
                tenantId.getValue(), enabled, c.salaries(), c.employerCost(), c.paye(), c.uif(), c.sdl(), c.netPay(), c.deductions(), c.eti(), actor);
        jdbc.update("INSERT INTO hr_gl_settings_history (tenant_id, old_values, new_values, reason, changed_by) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), text(before.enabled(), codes(before.codes())), text(enabled, c), req.reason().trim(), actor);
        return settings(tenantId);
    }

    private Totals totals(TenantId tenantId, UUID runId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(total_earnings),0), COALESCE(SUM(paye_amount),0), COALESCE(SUM(severance_tax),0), COALESCE(SUM(uif_employee),0),
                       COALESCE(SUM(uif_employer),0), COALESCE(SUM(sdl_amount),0), COALESCE(SUM(medical_aid),0), COALESCE(SUM(pension),0),
                       COALESCE(SUM(other_deductions),0), COALESCE(SUM(net_pay),0), COALESCE(SUM(eti_amount),0)
                  FROM hr_payslips WHERE tenant_id = ? AND pay_run_id = ?""",
                (rs, i) -> new Totals(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11)), tenantId.getValue(), runId);
    }

    /** What each mapped cost centre's people cost in this run: earnings, and the employer's UIF and SDL. Cost centres with no mapping stay in the company's lines. */
    private List<PayrollJournalRules.Centre> centres(TenantId tenantId, UUID runId) {
        return jdbc.query("""
                SELECT cc.code, m.salaries_code, m.employer_cost_code, COALESCE(SUM(p.total_earnings),0), COALESCE(SUM(p.uif_employer + p.sdl_amount),0)
                  FROM hr_payslips p
                  JOIN hr_run_cost_centre c ON c.tenant_id = p.tenant_id AND c.pay_run_id = p.pay_run_id AND c.employee_id = p.employee_id
                  JOIN hr_gl_cost_centre_accounts m ON m.tenant_id = c.tenant_id AND m.cost_centre_id = c.cost_centre_id
                  JOIN hr_cost_centres cc ON cc.id = c.cost_centre_id
                 WHERE p.tenant_id = ? AND p.pay_run_id = ?
                 GROUP BY cc.code, m.salaries_code, m.employer_cost_code ORDER BY cc.code""",
                (rs, i) -> new PayrollJournalRules.Centre(rs.getString(1), clean(rs.getString(2)), clean(rs.getString(3)), rs.getBigDecimal(4), rs.getBigDecimal(5)),
                tenantId.getValue(), runId);
    }

    @Transactional(readOnly = true)
    public PayrollJournalDtos.CentreView centreAccounts(TenantId tenantId) {
        List<PayrollJournalDtos.CentreAccounts> l = jdbc.query("""
                SELECT c.id, c.code, c.name, m.salaries_code, m.employer_cost_code, m.set_at
                  FROM hr_cost_centres c LEFT JOIN hr_gl_cost_centre_accounts m ON m.tenant_id = c.tenant_id AND m.cost_centre_id = c.id
                 WHERE c.tenant_id = ? ORDER BY c.code LIMIT 500""",
                (rs, i) -> new PayrollJournalDtos.CentreAccounts(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), tenantId.getValue());
        return new PayrollJournalDtos.CentreView(l, CENTRE_NOTE);
    }

    @Transactional
    public PayrollJournalDtos.CentreView saveCentreAccounts(TenantId tenantId, UUID costCentreId, PayrollJournalDtos.SetCentreAccounts req, UUID actor) {
        String sal = clean(req.salaries()), emp = clean(req.employerCost());
        for (String code : new String[]{sal, emp}) {
            String p = PayrollJournalRules.codeProblem(code);
            if (p != null) throw new IllegalArgumentException(p);
        }
        String why = PayrollJournalRules.reasonProblem(req.reason());
        if (why != null) throw new IllegalArgumentException(why);
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM hr_cost_centres WHERE tenant_id = ? AND id = ?", Integer.class, tenantId.getValue(), costCentreId);
        if (exists == null || exists == 0) throw new IllegalArgumentException("That cost centre was not found.");
        List<String[]> before = jdbc.query("SELECT salaries_code, employer_cost_code FROM hr_gl_cost_centre_accounts WHERE tenant_id = ? AND cost_centre_id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, tenantId.getValue(), costCentreId);
        String was = before.isEmpty() ? "none" : "salaries " + before.get(0)[0] + ", employer cost " + before.get(0)[1];
        if (sal == null && emp == null) {
            jdbc.update("DELETE FROM hr_gl_cost_centre_accounts WHERE tenant_id = ? AND cost_centre_id = ?", tenantId.getValue(), costCentreId);
        } else {
            jdbc.update("""
                    INSERT INTO hr_gl_cost_centre_accounts (tenant_id, cost_centre_id, salaries_code, employer_cost_code, set_by, set_at) VALUES (?, ?, ?, ?, ?, NOW())
                    ON CONFLICT (tenant_id, cost_centre_id) DO UPDATE SET salaries_code = EXCLUDED.salaries_code, employer_cost_code = EXCLUDED.employer_cost_code,
                        set_by = EXCLUDED.set_by, set_at = NOW()""", tenantId.getValue(), costCentreId, sal, emp, actor);
        }
        jdbc.update("INSERT INTO hr_gl_cost_centre_accounts_history (tenant_id, cost_centre_id, old_values, new_values, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), costCentreId, was, sal == null && emp == null ? "none" : "salaries " + sal + ", employer cost " + emp, req.reason().trim(), actor);
        return centreAccounts(tenantId);
    }

    private record Run(String number, String status, LocalDate payDate) {}

    private Run run(TenantId tenantId, UUID runId) {
        List<Run> l = jdbc.query("SELECT pay_run_number, status, pay_date FROM hr_pay_runs WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new Run(rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate()), tenantId.getValue(), runId);
        if (l.isEmpty()) throw new IllegalArgumentException("That pay run was not found.");
        return l.get(0);
    }

    private Set<String> accountCodes(TenantId tenantId) {
        return accounting == null ? null : accounting.getAccounts(tenantId).stream().map(AccountResponse::accountCode).collect(Collectors.toSet());
    }

    /** Not read-only: asking Accounting for the chart of accounts may set up the standard accounts the first time. */
    @Transactional
    public PayrollJournalDtos.Preview preview(TenantId tenantId, UUID runId) {
        Run run = run(tenantId, runId);
        PayrollJournalDtos.Settings s = settings(tenantId);
        List<Object[]> posted = jdbc.query("SELECT entry_number, posted_at FROM hr_gl_posting WHERE tenant_id = ? AND pay_run_id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getTimestamp(2).toInstant()}, tenantId.getValue(), runId);
        if (!posted.isEmpty())
            return new PayrollJournalDtos.Preview(runId, run.number(), run.status(), s.enabled(), true, (String) posted.get(0)[0], (Instant) posted.get(0)[1], List.of(), null, null);
        String problem = whyNot(tenantId, s, run);
        Plan plan = null;
        if (problem == null) {
            Set<String> chart = accountCodes(tenantId);
            plan = PayrollJournalRules.plan(totals(tenantId, runId), codes(s.codes()), chart == null ? null : chart::contains, centres(tenantId, runId));
            if (!plan.ok()) problem = plan.problem();
        }
        List<PayrollJournalDtos.Line> lines = plan == null || !plan.ok() ? List.of() : plan.lines().stream()
                .map(l -> new PayrollJournalDtos.Line(l.label(), l.accountCode(), l.debit(), l.credit())).toList();
        return new PayrollJournalDtos.Preview(runId, run.number(), run.status(), s.enabled(), false, null, null, lines, plan != null && plan.ok() ? plan.total() : null, problem);
    }

    private String whyNot(TenantId tenantId, PayrollJournalDtos.Settings s, Run run) {
        if (!s.enabled()) return "Posting to Accounting is not switched on for this company.";
        if (accounting == null || (seams != null && seams.skip(tenantId, "accounting", "hr:pay-run-finalised"))) return "Accounting is not switched on for this company.";
        if (!PayRunWorkflowRules.FINALISED.equals(run.status())) return "Only a finalised pay run can be posted.";
        return null;
    }

    /** Posts the run once. A repeated call returns the journal already made. Throws with a plain reason when it cannot post. */
    @Transactional
    public PayrollJournalDtos.Preview post(TenantId tenantId, UUID runId, UUID actor) {
        PayrollJournalDtos.Preview p = preview(tenantId, runId);
        if (p.posted()) return p;
        if (p.problem() != null) throw new IllegalStateException(p.problem());
        Run run = run(tenantId, runId);
        List<AccountResponse> chart = accounting.getAccounts(tenantId);
        List<CreateJournalEntryRequest.JournalLineRequest> lines = p.lines().stream().map(l -> new CreateJournalEntryRequest.JournalLineRequest(
                chart.stream().filter(a -> l.accountCode().equals(a.accountCode())).map(AccountResponse::id).findFirst().orElseThrow(),
                l.label() + " — " + run.number(), l.debit().signum() == 0 ? null : l.debit(), l.credit().signum() == 0 ? null : l.credit())).toList();
        JournalEntryResponse j = accounting.postOnce(tenantId, PostingKeys.of("hr", "pay-run-finalised", runId),
                new CreateJournalEntryRequest(run.payDate(), "Payroll " + run.number(), run.number(), "MANUAL", lines));
        jdbc.update("INSERT INTO hr_gl_posting (tenant_id, pay_run_id, journal_id, entry_number, total, posted_by) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                tenantId.getValue(), runId, j.id(), j.entryNumber(), p.total(), actor);
        log.info("[HR] Pay run {} posted to Accounting as {}", run.number(), j.entryNumber());
        return preview(tenantId, runId);
    }
}
