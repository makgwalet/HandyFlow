package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReportRules.Account;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A client's trial balance, profit and loss and balance sheet, read from posted journals only. Nothing is written. */
@Service
@RequiredArgsConstructor
public class BkReportService {

    private final JdbcTemplate jdbc;
    private final BkClientAccessService access;

    public record View(LocalDate from, LocalDate to, BkReportRules.Report report, int draftJournalsInRange) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenant, UUID clientId, LocalDate from, LocalDate to) {
        access.require(tenant, clientId);
        if (from == null || to == null) throw new HandyFlowException("Give the dates the report runs from and to.", HttpStatus.BAD_REQUEST, "REPORT_DATES");
        if (to.isBefore(from)) throw new HandyFlowException("The report cannot end before it starts.", HttpStatus.BAD_REQUEST, "REPORT_DATES");
        UUID t = tenant.getValue();
        java.sql.Date f = java.sql.Date.valueOf(from), e = java.sql.Date.valueOf(to);
        List<Account> accounts = jdbc.query(
                "SELECT a.account_code, a.account_name, a.account_type, "
                + "COALESCE(SUM(l.debit_amount)  FILTER (WHERE j.entry_date <= ?), 0), COALESCE(SUM(l.credit_amount) FILTER (WHERE j.entry_date <= ?), 0), "
                + "COALESCE(SUM(l.debit_amount)  FILTER (WHERE j.entry_date BETWEEN ? AND ? AND (j.reference IS NULL OR j.reference NOT LIKE 'YEAR END CLOSE%')), 0), "
                + "COALESCE(SUM(l.credit_amount) FILTER (WHERE j.entry_date BETWEEN ? AND ? AND (j.reference IS NULL OR j.reference NOT LIKE 'YEAR END CLOSE%')), 0) "
                + "FROM bk_journal_lines l JOIN bk_journal_entries j ON j.id = l.journal_entry_id JOIN bk_accounts a ON a.id = l.account_id "
                + "WHERE j.tenant_id = ? AND j.client_id = ? AND j.status = 'POSTED' AND j.deleted_at IS NULL "
                + "GROUP BY a.id, a.account_code, a.account_name, a.account_type ORDER BY a.account_code",
                (rs, n) -> new Account(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7)),
                e, e, f, e, f, e, t, clientId);
        Long drafts = jdbc.queryForObject("SELECT count(*) FROM bk_journal_entries WHERE tenant_id = ? AND client_id = ? AND status = 'DRAFT' AND deleted_at IS NULL AND entry_date <= ?",
                Long.class, t, clientId, e);
        return new View(from, to, BkReportRules.build(accounts), drafts == null ? 0 : drafts.intValue());
    }
}
