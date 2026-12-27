package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.application.OwedByCustomers;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Good;
import za.co.handyflow.platform.shared.Measure.Kind;
import za.co.handyflow.platform.shared.Measure.Period;
import za.co.handyflow.platform.shared.Measure.Scope;
import za.co.handyflow.platform.shared.Measure.Shown;
import za.co.handyflow.platform.shared.Measure.Sum;
import za.co.handyflow.platform.shared.Measure.Unit;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.ScopeFilter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Accounting measures of audit tab 7. The ledger keeps no branch, so a person whose accounting role is for some branches does not see them; only what customers owe is
 * known by branch, because it comes from the invoices.
 */
@Component
@RequiredArgsConstructor
public class AccountingMeasures implements MeasureSource {

    private static final String READ = "ACCOUNTING_READ";
    /** The accounts of the dashboard: what we charge and what we pay. */
    private static final String VAT_OUTPUT = "2100", VAT_INPUT = "1300";

    private final CashForecastService forecast;
    private final OwedByCustomers owed;
    private final ScopeFilter roles;

    @Override
    public Set<UUID> places(TenantId tenant, UUID person, Measure measure) {
        return MeasureSource.limit(ScopeFilter.both(new HashSet<>(owed.branches(tenant, person)), roles.records(tenant, person, "accounting", ScopeFilter.Source.INVOICE_BRANCH)));
    }

    @Override
    public List<Measure> measures() {
        return List.of(
                new Measure("accounting.bank-unmatched", "Unmatched bank lines").question("Which bank lines are not in the books yet?").rank(14)
                        .is(Kind.OPERATIONAL, Unit.COUNT, Period.NOW, Scope.WHOLE_COMPANY, Sum.COUNT, Good.LESS).needs(READ).oldestFirst().screen("/accounting/reconcile")
                        .source("Lines of the bank statements", "Lines that are not matched to an entry")
                        .parts("Bank account")
                        .rows("""
                            SELECT t.id::text AS row_id, t.transaction_date AS day, NULL::uuid AS place, b.account_name AS part, t.amount AS a, NULL::numeric AS b, '/accounting/reconcile' AS link,
                                   t.transaction_date AS on_day, b.account_name AS account, t.description AS description, t.reference AS reference, t.amount AS amount
                              FROM acc_bank_transactions t JOIN acc_bank_accounts b ON b.id = t.bank_account_id AND b.deleted_at IS NULL WHERE t.tenant_id = :tenant AND NOT t.reconciled""")
                        .recorded("SELECT 1 FROM acc_bank_transactions WHERE tenant_id = :tenant", "No data yet. Bring in a bank statement first")
                        .column("on_day", "Day", Shown.DAY).column("account", "Bank account", Shown.TEXT).column("description", "Description", Shown.TEXT).column("reference", "Reference", Shown.TEXT).column("amount", "Amount", Shown.MONEY),

                new Measure("accounting.cash-forecast", "Lowest cash in 13 weeks").question("Will we have enough cash in the next 13 weeks?").rank(24)
                        .is(Kind.FINANCIAL, Unit.MONEY, Period.NOW, Scope.WHOLE_COMPANY, Sum.SMALLEST_A, Good.MORE).needs(READ).oldestFirst().screen("/accounting/forecast")
                        .source("Cash in the ledger, open invoices, approved bills and items added by hand", "The Cash forecast page with its usual settings. The figure is the lowest balance of any week")
                        .rows(this::weeks)
                        .recorded(null, "No data yet. Add a bank account or an invoice first")
                        .column("week", "Week", Shown.TEXT).column("starts", "Starts", Shown.DAY).column("opening", "Opening", Shown.MONEY).column("money_in", "In", Shown.MONEY).column("money_out", "Out", Shown.MONEY).column("closing", "Closing", Shown.MONEY),

                new Measure("accounting.debtor-age", "Owed by customers").question("What do customers owe us, and how old is it?").rank(34)
                        .is(Kind.FINANCIAL, Unit.MONEY, Period.NOW, Scope.BRANCH, Sum.A, Good.NEITHER).needs(READ).needs("INVOICE_READ").oldestFirst().screen("/accounting/aging")
                        .source("Invoices that are not paid in full", "What is still owed after payments, credit notes and write-offs, VAT included")
                        .parts("Age", OwedByCustomers.ALL)
                        .rows(OwedByCustomers.records(false))
                        .recorded("SELECT 1 FROM invoices i WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND i.issued_at IS NOT NULL AND {in:i.branch_id}", "No data yet. Send your first invoice")
                        .column("due", "Due", Shown.DAY).column("number", "Invoice", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("part", "Age", Shown.TEXT).column("total", "Total", Shown.MONEY).column("balance", "Still owed", Shown.MONEY),

                new Measure("accounting.profit", "Profit against budget").question("Do we earn what we planned?").rank(45)
                        .is(Kind.MANAGEMENT, Unit.MONEY, Period.RANGE, Scope.WHOLE_COMPANY, Sum.A, Good.MORE).needs(READ).heavy().screen("/accounting/budgets")
                        .source("Posted entries on income and expense accounts", "Income less expenses. The plan is the active budget for the months that began in the period, as on the Budgets page")
                        .parts("What", "Income", "Expenses")
                        .rows("""
                            SELECT l.id::text AS row_id, e.entry_date AS day, NULL::uuid AS place, CASE x.account_type WHEN 'INCOME' THEN 'Income' ELSE 'Expenses' END AS part, l.credit_amount - l.debit_amount AS a, NULL::numeric AS b, '/accounting/journal' AS link,
                                   e.entry_date AS on_day, e.entry_number AS entry, x.account_code || ' ' || x.account_name AS account, COALESCE(l.description, e.description) AS description, l.credit_amount - l.debit_amount AS amount
                              FROM acc_journal_entries e JOIN acc_journal_lines l ON l.journal_entry_id = e.id JOIN acc_accounts x ON x.id = l.account_id
                             WHERE e.tenant_id = :tenant AND e.deleted_at IS NULL AND e.status IN ('POSTED', 'REVERSED') AND e.entry_date BETWEEN :from AND :to AND x.tenant_id = :tenant AND x.account_type IN ('INCOME', 'EXPENSE')""")
                        .target("""
                            SELECT sum(CASE x.account_type WHEN 'INCOME' THEN l.amount WHEN 'EXPENSE' THEN -l.amount END) FROM acc_budgets b JOIN acc_budget_lines l ON l.budget_id = b.id JOIN acc_accounts x ON x.id = l.account_id
                             WHERE b.tenant_id = :tenant AND b.status = 'ACTIVE' AND (b.start_date + make_interval(months => l.month_index::int))::date BETWEEN :from AND :to""")
                        .recorded("SELECT 1 WHERE FALSE", "No data yet. Nothing was posted to income or expenses in this period")
                        .column("on_day", "Day", Shown.DAY).column("entry", "Entry", Shown.TEXT).column("account", "Account", Shown.TEXT).column("description", "Description", Shown.TEXT).column("part", "What", Shown.TEXT).column("amount", "Amount", Shown.MONEY),

                new Measure("accounting.vat-due", "VAT due").question("How much VAT do we owe SARS?").rank(54)
                        .is(Kind.COMPLIANCE, Unit.MONEY, Period.TO_DATE, Scope.WHOLE_COMPANY, Sum.A, Good.LESS).needs(READ).heavy().screen("/accounting/vat")
                        .source("The VAT accounts %s and %s".formatted(VAT_OUTPUT, VAT_INPUT), "VAT on sales less VAT on purchases, with what was paid to SARS taken off. Below zero means that SARS owes you. As on the Accounting dashboard")
                        .parts("What", "VAT on sales", "VAT on purchases")
                        .rows("""
                            SELECT l.id::text AS row_id, e.entry_date AS day, NULL::uuid AS place, CASE x.account_code WHEN '%1$s' THEN 'VAT on sales' ELSE 'VAT on purchases' END AS part, l.credit_amount - l.debit_amount AS a, NULL::numeric AS b, '/accounting/journal' AS link,
                                   e.entry_date AS on_day, e.entry_number AS entry, COALESCE(l.description, e.description) AS description, l.credit_amount - l.debit_amount AS amount
                              FROM acc_accounts x JOIN acc_journal_lines l ON l.account_id = x.id JOIN acc_journal_entries e ON e.id = l.journal_entry_id
                             WHERE x.tenant_id = :tenant AND x.account_code IN ('%1$s', '%2$s') AND e.tenant_id = :tenant AND e.deleted_at IS NULL AND e.status IN ('POSTED', 'REVERSED') AND e.entry_date BETWEEN :from AND :to
                            UNION ALL
                            SELECT 'opening' || x.id, DATE '1900-01-01', NULL::uuid, CASE x.account_code WHEN '%1$s' THEN 'VAT on sales' ELSE 'VAT on purchases' END, -x.opening_balance, NULL::numeric, '/accounting/opening',
                                   NULL::date, 'Opening balance', x.account_name, -x.opening_balance
                              FROM acc_accounts x WHERE x.tenant_id = :tenant AND x.account_code IN ('%1$s', '%2$s') AND x.opening_balance <> 0 AND DATE '1900-01-01' BETWEEN :from AND :to""".formatted(VAT_OUTPUT, VAT_INPUT))
                        .recorded("SELECT 1 FROM acc_journal_entries WHERE tenant_id = :tenant AND deleted_at IS NULL AND status IN ('POSTED', 'REVERSED') AND entry_date <= :to", "No data yet. Nothing has been posted")
                        .column("on_day", "Day", Shown.DAY).column("entry", "Entry", Shown.TEXT).column("part", "What", Shown.TEXT).column("description", "Description", Shown.TEXT).column("amount", "Amount", Shown.MONEY),

                new Measure("accounting.periods-open", "Periods left open").question("Which finished months and VAT periods can still be changed?").rank(55)
                        .is(Kind.COMPLIANCE, Unit.COUNT, Period.NOW, Scope.WHOLE_COMPANY, Sum.COUNT, Good.LESS).needs(READ).oldestFirst().screen("/accounting/close")
                        .source("The period lock and the VAT periods", "Finished months with entries that are after the lock date, and finished VAT periods that were not handed in")
                        .parts("What")
                        .rows("""
                            SELECT 'm' || m.month AS row_id, (m.month + interval '1 month - 1 day')::date AS day, NULL::uuid AS place, 'Months' AS part, NULL::numeric AS a, NULL::numeric AS b, '/accounting/lock' AS link,
                                   to_char(m.month, 'FMMonth YYYY') AS period, (m.month + interval '1 month - 1 day')::date AS ended, 'Not locked' AS state
                              FROM (SELECT DISTINCT date_trunc('month', e.entry_date)::date AS month FROM acc_journal_entries e WHERE e.tenant_id = :tenant AND e.deleted_at IS NULL AND e.status IN ('POSTED', 'REVERSED')
                                       AND e.entry_date > COALESCE((SELECT k.locked_through FROM acc_lock_dates k WHERE k.tenant_id = :tenant), DATE '1900-01-01') AND e.entry_date < date_trunc('month', :today)) m
                            UNION ALL
                            SELECT 'v' || v.id, v.period_end, NULL::uuid, 'VAT periods', NULL::numeric, NULL::numeric, '/accounting/vat', to_char(v.period_start, 'FMDD FMMonth') || ' to ' || to_char(v.period_end, 'FMDD FMMonth YYYY'), v.period_end, CASE v.status WHEN 'OPEN' THEN 'Open' ELSE 'Closed, not handed in' END
                              FROM acc_vat_periods v WHERE v.tenant_id = :tenant AND v.status <> 'SUBMITTED' AND v.period_end < :today""")
                        .recorded("SELECT 1 FROM acc_journal_entries WHERE tenant_id = :tenant AND deleted_at IS NULL AND status IN ('POSTED', 'REVERSED') UNION ALL SELECT 1 FROM acc_vat_periods WHERE tenant_id = :tenant", "No data yet. Nothing has been posted")
                        .column("period", "Period", Shown.TEXT).column("part", "What", Shown.TEXT).column("ended", "Ended", Shown.DAY).column("state", "State", Shown.TEXT));
    }

    /** The Cash forecast page itself. The balance of today counts too: it can be the lowest. */
    private List<Map<String, Object>> weeks(TenantId tenant, LocalDate today, Set<UUID> places) {
        var f = forecast.forecast(tenant, CashForecastRules.Assumptions.defaults(), null);
        if (f.openingCash().signum() == 0 && f.items().isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> now = new HashMap<>();
        now.put("row_id", "00"); now.put("day", today); now.put("a", f.openingCash()); now.put("link", "/accounting/forecast");
        now.put("week", "Today"); now.put("starts", today); now.put("closing", f.openingCash());
        out.add(now);
        for (var w : f.weeks()) {
            Map<String, Object> r = new HashMap<>();
            r.put("row_id", "%02d".formatted(w.index() + 1)); r.put("day", w.start()); r.put("a", w.closing()); r.put("link", "/accounting/forecast");
            r.put("week", "Week " + (w.index() + 1)); r.put("starts", w.start()); r.put("opening", w.opening()); r.put("money_in", w.in()); r.put("money_out", w.out()); r.put("closing", w.closing());
            out.add(r);
        }
        return out;
    }
}
