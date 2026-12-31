package za.co.handyflow.platform.ap.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.ap.dto.CancelledBillWithJournal;
import za.co.handyflow.platform.ap.dto.CancelledBillWithJournal.Line;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bills that were cancelled before cancelling reversed the journal (V1548). Reads only: an accountant decides, and posts the reversal under Accounting, Journal entries. */
@Service
@RequiredArgsConstructor
public class ApCancelledBillsReport {

    /** A journal that was reversed has status REVERSED, so POSTED means that it still counts on its own. */
    private static final String SQL = """
            SELECT b.id, b.bill_number, b.supplier_name, b.bill_date, b.total_amount, b.vat_amount, e.id AS journal_id, e.entry_number, e.entry_date,
                   (SELECT r.entry_number FROM acc_journal_entries r WHERE r.tenant_id = b.tenant_id AND r.reverses_entry_id = e.id AND r.status = 'DRAFT' AND r.deleted_at IS NULL LIMIT 1) AS waiting
              FROM ap_bills b JOIN acc_journal_entries e ON e.tenant_id = b.tenant_id AND e.id = b.journal_entry_id
             WHERE b.tenant_id = ? AND b.status = 'CANCELLED' AND b.deleted_at IS NULL AND e.status = 'POSTED' AND e.deleted_at IS NULL
             ORDER BY e.entry_date, b.bill_number LIMIT 500""";

    private static final String LINES = """
            SELECT a.account_code, a.account_name, l.credit_amount, l.debit_amount FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id AND a.tenant_id = l.tenant_id
             WHERE l.tenant_id = ? AND l.journal_entry_id = ? ORDER BY l.sort_order""";

    private final JdbcTemplate jdbc;
    private final AccountingFacade accounting;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    @Transactional(readOnly = true)
    public List<CancelledBillWithJournal> list(TenantId tenant) {
        LocalDate today = BusinessCalendar.todayOf(calendar, tenant);
        List<CancelledBillWithJournal> out = new ArrayList<>();
        for (CancelledBillWithJournal b : jdbc.query(SQL, (rs, i) -> new CancelledBillWithJournal(rs.getObject("id", UUID.class), rs.getString("bill_number"), rs.getString("supplier_name"),
                rs.getObject("bill_date", LocalDate.class), rs.getBigDecimal("total_amount"), rs.getBigDecimal("vat_amount"), rs.getObject("journal_id", UUID.class), rs.getString("entry_number"),
                rs.getObject("entry_date", LocalDate.class), rs.getString("waiting"), false, today, List.of()), tenant.getValue())) {
            List<Line> lines = jdbc.query(LINES, (rs, i) -> new Line(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), tenant.getValue(), b.journalId());
            boolean declared = b.vatAmount().signum() > 0 && accounting.vatDeclared(tenant, b.journalDate());
            out.add(new CancelledBillWithJournal(b.billId(), b.billNumber(), b.supplierName(), b.billDate(), b.totalAmount(), b.vatAmount(), b.journalId(), b.journalNumber(), b.journalDate(),
                    b.waitingReversal(), declared, b.journalDate().isAfter(today) ? b.journalDate() : today, lines));
        }
        return out;
    }
}
