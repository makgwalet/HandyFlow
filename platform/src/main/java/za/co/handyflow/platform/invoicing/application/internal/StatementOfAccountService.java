package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.domain.model.CreditNote;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceWriteOffRepository;
import za.co.handyflow.platform.invoicing.domain.repository.CreditNoteRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * FIX: "no statement of account PDF" gap — a rolled-up "everything you owe
 * us" document across a customer's invoices, standard in most invoicing
 * tools for large/recurring clients.
 * <p>
 * This is also the first place "net amount actually owed" (invoice.total −
 * amountPaid − credit notes against it) gets computed anywhere in the
 * codebase — CreditNote's own doc comment explicitly left that
 * computation "to callers/reporting" rather than baking it into Invoice
 * itself. This is that caller.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatementOfAccountService {

    private final InvoiceRepository invoiceRepo;
    private final CreditNoteRepository creditNoteRepo;
    private final CrmFacade crmFacade;
    private final InvoicePaymentTermsResolver paymentTermsResolver;
    private final InvoiceWriteOffRepository writeOffRepo;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }



    public record InvoiceStatementLine(
            String invoiceNumber, LocalDate issuedDate, LocalDate dueDate, boolean dueDateEstimated,
            BigDecimal total, BigDecimal amountPaid, BigDecimal creditedTotal,
            BigDecimal balance, int daysOverdue
    ) {}

    public record CustomerStatement(
            String customerName, String customerEmail,
            LocalDate periodFrom, LocalDate periodTo,
            List<InvoiceStatementLine> lines,
            BigDecimal totalBilled, BigDecimal totalPaid, BigDecimal totalCredited, BigDecimal totalOutstanding,
            BigDecimal current, BigDecimal days1to30, BigDecimal days31to60, BigDecimal days61to90, BigDecimal days90plus,
            /** The dated account activity with a running balance. */
            StatementLedger.Result ledger,
            /** True/false when checked against the invoices; null when the period does not reach today so it cannot be checked. */
            Boolean ledgerReconciles
    ) {}

    @Transactional(readOnly = true)
    public CustomerStatement buildStatement(TenantId tenantId, UUID customerId, LocalDate from, LocalDate to) {
        var customer = crmFacade.findCustomerById(tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", customerId.toString()));

        // Only issued invoices belong on a statement — a DRAFT was never sent, so it's not "owed" yet.
        List<Invoice> invoices = invoiceRepo.findByCustomer(tenantId, customerId).stream()
                .filter(i -> i.getIssuedAt() != null)
                .filter(i -> i.getStatus() != InvoiceStatus.CANCELLED)   // a voided invoice is not owed
                .filter(i -> {
                    LocalDate issuedDate = i.getIssuedAt().atZone(za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate();
                    return (from == null || !issuedDate.isBefore(from)) && (to == null || !issuedDate.isAfter(to));
                })
                .toList();

        LocalDate today = today(tenantId);
        BigDecimal current = BigDecimal.ZERO, d30 = BigDecimal.ZERO, d60 = BigDecimal.ZERO,
                d90 = BigDecimal.ZERO, d90p = BigDecimal.ZERO;
        BigDecimal totalBilled = BigDecimal.ZERO, totalPaid = BigDecimal.ZERO, totalCredited = BigDecimal.ZERO;

        Map<UUID, List<CreditNote>> creditNotes = creditNoteRepo.findByCustomer(tenantId, customerId).stream().collect(Collectors.groupingBy(CreditNote::getInvoiceId));

        List<InvoiceStatementLine> lines = new ArrayList<>();
        for (Invoice inv : invoices) {
            BigDecimal creditedTotal = creditNotes.getOrDefault(inv.getId(), List.of()).stream().filter(CreditNote::isIssued)
                    .map(CreditNote::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal balance = inv.getBalanceDue();   // finance patch F8: the same balance everywhere

            LocalDate issuedDate = inv.getIssuedAt().atZone(za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate();
            // FIX: invoices with no explicit dueDate previously always
            // landed in "Current" regardless of age — confirmed via real
            // testing (several invoices showing "Due: —" on a statement,
            // silently excluded from aging entirely no matter how old or
            // unpaid). Falls back to the tenant's resolved payment terms
            // (same defensive parsing InvoicePaymentTermsResolver already
            // does for issueInvoice()) so an undated invoice ages the same
            // way a dated one would, rather than being treated as
            // permanently safe. dueDateEstimated flags this for the PDF so
            // the statement is honest about which dates are explicit vs
            // derived.
            boolean dueDateEstimated = inv.getDueDate() == null;
            LocalDate dueDate = dueDateEstimated
                    ? paymentTermsResolver.resolveDueDate(tenantId, inv.getCustomerId(), issuedDate)
                    : inv.getDueDate();
            int daysOverdue = balance.compareTo(BigDecimal.ZERO) > 0
                    ? (int) Math.max(0, ChronoUnit.DAYS.between(dueDate, today))
                    : 0;

            if (balance.compareTo(BigDecimal.ZERO) > 0) {
                if (daysOverdue == 0) current = current.add(balance);
                else if (daysOverdue <= 30) d30 = d30.add(balance);
                else if (daysOverdue <= 60) d60 = d60.add(balance);
                else if (daysOverdue <= 90) d90 = d90.add(balance);
                else d90p = d90p.add(balance);
            }

            totalBilled = totalBilled.add(inv.getTotal());
            totalPaid = totalPaid.add(inv.getAmountPaid());
            totalCredited = totalCredited.add(creditedTotal);

            lines.add(new InvoiceStatementLine(inv.getInvoiceNumber(), issuedDate, dueDate, dueDateEstimated,
                    inv.getTotal(), inv.getAmountPaid(), creditedTotal, balance, daysOverdue));
        }

        BigDecimal totalOutstanding = totalBilled.subtract(totalPaid).subtract(totalCredited).max(BigDecimal.ZERO);

        List<Invoice> everyIssued = invoiceRepo.findByCustomer(tenantId, customerId).stream().filter(i -> i.getIssuedAt() != null).toList();
        StatementLedger.Result ledger = StatementLedger.build(ledgerTxns(tenantId, customerId, everyIssued, creditNotes), from, to);
        Boolean reconciles = to == null || !to.isBefore(today) ? checkLedger(tenantId, customerId, everyIssued, ledger) : null;
        if (Boolean.FALSE.equals(reconciles)) {
            log.warn("Statement ledger for customer={} tenant={} does not agree with the invoice balances", customerId, tenantId);
        }

        return new CustomerStatement(
                customer.name(), customer.email(), from, to, lines,
                totalBilled, totalPaid, totalCredited, totalOutstanding,
                current, d30, d60, d90, d90p, ledger, reconciles);
    }

    /** The ledger's closing balance against the invoices' open balances less the customer's unused credit. */
    private Boolean checkLedger(TenantId tenantId, UUID customerId, List<Invoice> issued, StatementLedger.Result all) {
        BigDecimal open = issued.stream().filter(i -> i.getStatus() != InvoiceStatus.CANCELLED && i.getStatus() != InvoiceStatus.DRAFT)
                .map(Invoice::getBalanceDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal unused = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount - allocated), 0) FROM customer_receipts
                 WHERE tenant_id = ? AND customer_id = ? AND kind IN ('PAYMENT', 'CREDIT_NOTE')""", BigDecimal.class, tenantId.getValue(), customerId);
        BigDecimal pendingRefunds = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM customer_refunds WHERE tenant_id = ? AND customer_id = ? AND status = 'PENDING'""",
                BigDecimal.class, tenantId.getValue(), customerId);
        return StatementLedger.reconciles(all.closing(), open, unused.add(pendingRefunds));
    }

    /** Every dated movement on the customer's account, all time (the ledger folds what is before the period into the opening balance). */
    private List<StatementLedger.Txn> ledgerTxns(TenantId tenantId, UUID customerId, List<Invoice> issued, Map<UUID, List<CreditNote>> creditNotes) {
        java.time.ZoneId zone = za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId);
        var writeOffs = writeOffRepo.findForCustomer(tenantId.getValue(), customerId).stream().collect(Collectors.groupingBy(w -> w.getInvoiceId()));
        List<StatementLedger.Txn> t = new ArrayList<>();
        for (Invoice inv : issued) {
            if (inv.getStatus() == InvoiceStatus.DRAFT) continue;
            String n = inv.getInvoiceNumber();
            t.add(new StatementLedger.Txn(inv.getIssuedAt().atZone(zone).toLocalDate(), StatementLedger.Kind.INVOICE, n,
                    inv.getTitle() == null || inv.getTitle().isBlank() ? "Invoice " + n : inv.getTitle().trim(), inv.getTotal(), null));
            if (inv.getStatus() == InvoiceStatus.CANCELLED && inv.getVoidedAt() != null) {
                t.add(new StatementLedger.Txn(inv.getVoidedAt().atZone(zone).toLocalDate(), StatementLedger.Kind.VOID, n, "Invoice " + n + " voided", null, inv.getTotal()));
            }
            for (CreditNote cn : creditNotes.getOrDefault(inv.getId(), List.of())) {
                if (!cn.isIssued() || cn.getIssuedAt() == null) continue;
                t.add(new StatementLedger.Txn(cn.getIssuedAt().atZone(zone).toLocalDate(), StatementLedger.Kind.CREDIT_NOTE, cn.getCreditNoteNumber(),
                        "Credit note against " + n, null, cn.getTotal()));
            }
            for (var w : writeOffs.getOrDefault(inv.getId(), List.of())) {
                if (!"APPROVED".equals(w.getStatus()) || w.getWrittenOffOn() == null) continue;
                t.add(new StatementLedger.Txn(w.getWrittenOffOn(), StatementLedger.Kind.WRITE_OFF, n, "Written off as bad debt: " + n, null, w.getAmount()));
            }
        }
        jdbc.query("""
                SELECT receipt_number, received_on, amount, method, reference FROM customer_receipts
                 WHERE tenant_id = ? AND customer_id = ? AND kind = 'PAYMENT'""", rs -> {
            String method = rs.getString(4), ref = rs.getString(5);
            String d = "Payment received" + (method == null || method.isBlank() ? "" : " (" + method.trim() + ")") + (ref == null || ref.isBlank() ? "" : " ref " + ref.trim());
            t.add(new StatementLedger.Txn(rs.getDate(2).toLocalDate(), StatementLedger.Kind.PAYMENT, rs.getString(1), d, null, rs.getBigDecimal(3)));
        }, tenantId.getValue(), customerId);
        jdbc.query("""
                SELECT refund_number, refunded_on, amount FROM customer_refunds
                 WHERE tenant_id = ? AND customer_id = ? AND status = 'ISSUED'""", rs -> {
            t.add(new StatementLedger.Txn(rs.getDate(2).toLocalDate(), StatementLedger.Kind.REFUND, rs.getString(1), "Refund paid to customer", rs.getBigDecimal(3), null));
        }, tenantId.getValue(), customerId);
        return t;
    }
}