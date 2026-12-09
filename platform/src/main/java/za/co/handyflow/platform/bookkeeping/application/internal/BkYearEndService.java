package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndRules.Balance;
import za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndRules.Closing;
import za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndRules.Counts;
import za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndRules.Range;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.bookkeeping.dto.CreateBkJournalEntryRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Financial year end for a client: a checklist and a DRAFT closing journal. The draft moves the year's revenue and expense balances to retained earnings and
 * nothing more (no tax, depreciation, accruals or statements); it is posted, and the months closed, through the ordinary steps. Only posted journals count.
 */
@Service
@RequiredArgsConstructor
public class BkYearEndService {
    static final String RETAINED_EARNINGS_CODE = "3100";

    public record View(Integer yearEndMonth, Integer endYear, LocalDate from, LocalDate to, BigDecimal revenue, BigDecimal expenses, BigDecimal netProfit,
                       List<String> warnings, String problem, boolean canDraft, String closingNumber, String retainedEarningsCode) {}

    private final JdbcTemplate jdbc;
    private final BkJournalService journals;
    private final BkClientAccessService access;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public View view(TenantId tenant, UUID clientId, Integer endYear) {
        access.require(tenant, clientId);
        Integer month = yearEndMonth(tenant, clientId);
        if (month == null) return new View(null, null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(),
                BkYearEndRules.problem(false, true, false, false, true, RETAINED_EARNINGS_CODE), false, null, RETAINED_EARNINGS_CODE);
        int year = endYear != null ? endYear : BkYearEndRules.defaultEndYear(month, LocalDate.now());
        return compute(tenant, clientId, month, year).view;
    }

    @Transactional
    public Integer setYearEnd(TenantId tenant, UUID clientId, int month, UUID by) {
        access.require(tenant, clientId);
        if (month < 1 || month > 12) throw new HandyFlowException("The year end month must be between 1 and 12.", HttpStatus.BAD_REQUEST, "BK_YEAR_END_MONTH");
        Integer was = yearEndMonth(tenant, clientId);
        jdbc.update("INSERT INTO bk_client_year_ends (client_id, tenant_id, year_end_month, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (client_id) DO UPDATE SET year_end_month = EXCLUDED.year_end_month, updated_by = EXCLUDED.updated_by, updated_at = now()", clientId, tenant.getValue(), month, by);
        trail.record(tenant, "BK_YEAR_END_SET", "BK_CLIENT", clientId, Map.of("month", String.valueOf(was)), Map.of("month", month, "by", String.valueOf(by)));
        return month;
    }

    /** Drafts the closing journal for the year. It is a draft: it still has to be checked and posted like any journal. */
    @Transactional
    public BkJournalEntryResponse draftClosing(TenantId tenant, UUID clientId, Integer endYear, UUID by) {
        access.require(tenant, clientId);
        Integer month = yearEndMonth(tenant, clientId);
        if (month == null) throw new HandyFlowException(BkYearEndRules.problem(false, true, false, false, true, RETAINED_EARNINGS_CODE), HttpStatus.CONFLICT, "BK_YEAR_END_NOT_READY");
        int year = endYear != null ? endYear : BkYearEndRules.defaultEndYear(month, LocalDate.now());
        Computed c = compute(tenant, clientId, month, year);
        if (c.view.problem != null) throw new HandyFlowException(c.view.problem, HttpStatus.CONFLICT, "BK_YEAR_END_NOT_READY");
        List<CreateBkJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
        for (BkYearEndRules.Line l : c.closing.lines()) lines.add(new CreateBkJournalEntryRequest.JournalLineRequest(l.accountId(), l.description(), l.debit(), l.credit()));
        String what = c.closing.netProfit().signum() >= 0 ? "net profit" : "net loss";
        BkJournalEntryResponse draft = journals.createJournal(tenant, by, new CreateBkJournalEntryRequest(clientId, c.range.to(),
                "Year end close FY" + year + ": " + what + " of R" + c.closing.netProfit().abs().toPlainString() + " to retained earnings",
                BkYearEndRules.reference(year), "MANUAL", lines));
        trail.record(tenant, "BK_YEAR_END_DRAFTED", "BK_CLIENT", clientId, Map.of(),
                Map.of("year", year, "journal", draft.entryNumber(), "netProfit", c.closing.netProfit().toPlainString(), "by", String.valueOf(by)));
        return draft;
    }

    private record Computed(View view, Closing closing, Range range) {}

    private Computed compute(TenantId tenant, UUID clientId, int month, int year) {
        UUID t = tenant.getValue();
        Range range = BkYearEndRules.range(month, year);
        List<Balance> balances = jdbc.query(
                "SELECT a.id, a.account_code, a.account_name, a.account_type, SUM(l.debit_amount - l.credit_amount) AS net "
                + "FROM bk_journal_lines l JOIN bk_journal_entries e ON e.id = l.journal_entry_id JOIN bk_accounts a ON a.id = l.account_id "
                + "WHERE e.tenant_id = ? AND e.client_id = ? AND e.status = 'POSTED' AND e.deleted_at IS NULL AND e.entry_date BETWEEN ? AND ? "
                + "AND (e.reference IS NULL OR e.reference NOT LIKE 'YEAR END CLOSE%') AND a.account_type IN ('REVENUE', 'EXPENSE') "
                + "GROUP BY a.id, a.account_code, a.account_name, a.account_type HAVING SUM(l.debit_amount - l.credit_amount) <> 0 ORDER BY a.account_code",
                (rs, i) -> new Balance((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5)),
                t, clientId, java.sql.Date.valueOf(range.from()), java.sql.Date.valueOf(range.to()));
        List<UUID> re = jdbc.query("SELECT id FROM bk_accounts WHERE tenant_id = ? AND client_id = ? AND account_code = ?", (rs, i) -> (UUID) rs.getObject(1), t, clientId, RETAINED_EARNINGS_CODE);
        Closing closing = BkYearEndRules.closing(balances, re.isEmpty() ? null : re.get(0));
        List<String> existing = jdbc.queryForList("SELECT entry_number FROM bk_journal_entries WHERE tenant_id = ? AND client_id = ? AND reference = ? AND deleted_at IS NULL", String.class, t, clientId, BkYearEndRules.reference(year));
        List<String> status = jdbc.queryForList("SELECT status FROM bk_periods WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND period_month = ?", String.class, t, clientId, year, month);
        boolean finalOpen = status.isEmpty() || "OPEN".equals(status.get(0));
        int startIdx = range.from().getYear() * 12 + range.from().getMonthValue(), endIdx = year * 12 + month;
        Counts counts = new Counts(
                count("SELECT count(*) FROM bk_journal_entries WHERE tenant_id = ? AND client_id = ? AND status = 'DRAFT' AND deleted_at IS NULL AND entry_date BETWEEN ? AND ?", t, clientId, java.sql.Date.valueOf(range.from()), java.sql.Date.valueOf(range.to())),
                count("SELECT count(*) FROM bk_bank_transactions WHERE tenant_id = ? AND client_id = ? AND reconciled = false AND transaction_date BETWEEN ? AND ?", t, clientId, java.sql.Date.valueOf(range.from()), java.sql.Date.valueOf(range.to())),
                count("SELECT count(*) FROM bk_periods WHERE tenant_id = ? AND client_id = ? AND status = 'OPEN' AND (period_year * 12 + period_month) BETWEEN ? AND ?", t, clientId, startIdx, endIdx - 1));
        String problem = BkYearEndRules.problem(true, finalOpen, !existing.isEmpty(), !closing.lines().isEmpty(), !re.isEmpty(), RETAINED_EARNINGS_CODE);
        View v = new View(month, year, range.from(), range.to(), closing.revenue(), closing.expenses(), closing.netProfit(), BkYearEndRules.warnings(counts),
                problem, problem == null, existing.isEmpty() ? null : existing.get(0), RETAINED_EARNINGS_CODE);
        return new Computed(v, closing, range);
    }

    private Integer yearEndMonth(TenantId tenant, UUID clientId) {
        List<Integer> r = jdbc.queryForList("SELECT year_end_month FROM bk_client_year_ends WHERE tenant_id = ? AND client_id = ?", Integer.class, tenant.getValue(), clientId);
        return r.isEmpty() ? null : r.get(0);
    }

    private int count(String sql, Object... args) { Long n = jdbc.queryForObject(sql, Long.class, args); return n == null ? 0 : n.intValue(); }
}
