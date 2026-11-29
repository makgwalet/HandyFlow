package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;
import za.co.handyflow.platform.accounting.domain.rules.SubLedgerRules;
import za.co.handyflow.platform.accounting.dto.ArReconciliationResponse;
import za.co.handyflow.platform.accounting.dto.UnpostedInvoiceResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Accounts Receivable (1100) in the posted ledger as at today's business date, against the open invoice balances the
 * aging report uses (invoice total less receipts and credit notes). The decision is {@link SubLedgerRules}.
 */
@Service
@RequiredArgsConstructor
public class SubLedgerService {

    static final String RECEIVABLE = "1100";

    private final AccAccountRepository accounts;
    private final LedgerAggregates aggregates;
    private final AccountingClock clock;
    private final AccountingService accountingService;
    private final LedgerPostingService ledgerPosting;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public ArReconciliationResponse arReconciliation(TenantId tenantId) {
        LocalDate today = clock.today(tenantId);
        BigDecimal ledger = BigDecimal.ZERO;
        AccAccount ar = accounts.findByTenantAndCode(tenantId, RECEIVABLE).orElse(null);
        if (ar != null) {
            Sums s = aggregates.sumsByAccount(tenantId.getValue(), LedgerAggregates.BEGINNING, today).get(ar.getId());
            ledger = nz(ar.getOpeningBalance());
            if (s != null) ledger = ledger.add(nz(s.debit())).subtract(nz(s.credit()));
        }
        BigDecimal invoices = accountingService.getArAging(tenantId).total();
        long problems = ledgerPosting.openCount(tenantId);
        Long drafts = jdbc.queryForObject(DashboardService.DRAFT_COUNT, Long.class, tenantId.getValue());
        var r = SubLedgerRules.compare(ledger, invoices, problems, drafts == null ? 0 : drafts);
        return new ArReconciliationResponse(today, r.ledger(), r.invoices(), r.difference(), r.matches(), r.hints(), problems, drafts == null ? 0 : drafts);
    }

    static final String UNPOSTED = """
            SELECT i.id, i.invoice_number, COALESCE(c.name, i.walkin_client_name, ''), i.issued_at, i.total,
                   EXISTS (SELECT 1 FROM acc_posting_failures f
                            WHERE f.tenant_id = i.tenant_id AND f.status = 'OPEN'
                              AND f.source_key = 'invoicing:invoice-issued:' || i.id) AS queued
              FROM invoices i
              LEFT JOIN customers c ON c.id = i.customer_id
             WHERE i.tenant_id = ? AND i.status NOT IN ('DRAFT', 'CANCELLED') AND i.deleted_at IS NULL
               AND NOT EXISTS (SELECT 1 FROM acc_journal_entries j
                                WHERE j.tenant_id = i.tenant_id AND j.deleted_at IS NULL
                                  AND j.source_key = 'invoicing:invoice-issued:' || i.id)
             ORDER BY i.issued_at NULLS LAST, i.invoice_number""";

    /** Issued invoices with no issuance journal, oldest first, up to {@link SubLedgerRules#MAX_LISTED}. */
    @Transactional(readOnly = true)
    public UnpostedInvoiceResponse unpostedInvoices(TenantId tenantId) {
        var all = jdbc.query(UNPOSTED, (rs, n) -> new UnpostedInvoiceResponse.Line(
                rs.getObject(1, java.util.UUID.class), rs.getString(2), rs.getString(3),
                rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toLocalDateTime().toLocalDate(),
                rs.getBigDecimal(5), rs.getBoolean(6)), tenantId.getValue());
        BigDecimal total = all.stream().map(l -> nz(l.total())).reduce(BigDecimal.ZERO, BigDecimal::add);
        var shown = all.size() > SubLedgerRules.MAX_LISTED ? all.subList(0, SubLedgerRules.MAX_LISTED) : all;
        return new UnpostedInvoiceResponse(List.copyOf(shown), all.size(), total, all.size() > shown.size(),
                SubLedgerRules.unpostedNote(all.size(), total, all.stream().filter(UnpostedInvoiceResponse.Line::queued).count()));
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
