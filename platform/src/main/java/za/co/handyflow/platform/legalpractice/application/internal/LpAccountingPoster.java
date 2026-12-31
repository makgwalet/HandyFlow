package za.co.handyflow.platform.legalpractice.application.internal;

import za.co.handyflow.platform.legalpractice.domain.model.LpInvoice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Posts the firm's own earned-revenue GL entries — the AR-debit(1100)/
 * Revenue-credit(4000) journal, exactly the pattern {@code ExpenseAccountingPoster}
 * / {@code ClinicBillingService} / {@code FmBillingService} / {@code TrainProvBillingService}
 * all use, confirmed by direct read of {@code AccountingFacade} and
 * {@code ExpenseAccountingPoster} this session. Called from exactly two
 * places, per the module's own scope decision: {@code LpBillingService.recordPayment()}
 * (an ordinary business-account payment against a sent invoice) and
 * {@code LpTrustTransactionService.transferToBusiness()} (the firm drawing
 * its own earned fees out of a client's trust deposit to settle the same
 * kind of invoice). Both represent the firm recognising real earned
 * revenue against an invoice — RECEIPT/DISBURSEMENT_PAYMENT/REFUND trust
 * movements never call this, because that money was never the firm's own
 * revenue.
 * <p>
 * Never throws — a GL posting failure (missing Chart of Accounts entries,
 * a transient accounting-service error) must never block or roll back the
 * business operation that triggered it. Every failure is caught and
 * logged, matching {@code ExpenseAccountingPoster}'s own documented
 * contract.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LpAccountingPoster {

    private static final String AR_ACCOUNT_CODE = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE = "2100";

    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    /**
     * A payment on an invoice, already applied to it. The VAT in it goes to output VAT and the rest to revenue; over all payments the VAT adds up to the invoice's VAT.
     * An invoice from before the company's VAT setting counted here is posted as it always was, in one amount.
     */
    public void postPayment(TenantId tenantId, LpInvoice invoice, BigDecimal amount) {
        if (invoice.getVatType() == null || invoice.getVatAmount().signum() == 0) { postInvoiceRevenue(tenantId, invoice.getInvoiceNumber(), amount); return; }
        BigDecimal paid = invoice.getAmountPaid();
        post(tenantId, invoice.getInvoiceNumber(), amount, vatIn(invoice, paid).subtract(vatIn(invoice, paid.subtract(amount))));
    }

    private static BigDecimal vatIn(LpInvoice i, BigDecimal paid) {
        return i.getVatAmount().multiply(paid.min(i.getTotalAmount())).divide(i.getTotalAmount(), 2, java.math.RoundingMode.HALF_UP);
    }

    public void postInvoiceRevenue(TenantId tenantId, String invoiceNumber, BigDecimal amount) { post(tenantId, invoiceNumber, amount, BigDecimal.ZERO); }

    private void post(TenantId tenantId, String invoiceNumber, BigDecimal amount, BigDecimal vat) {
        if (seams != null && seams.skip(tenantId, "accounting", "legalpractice:invoice")) return;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountId(accounts, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountId(accounts, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                log.warn("Chart of Accounts missing account {} or {} for tenant={} — invoice={} revenue not posted",
                        AR_ACCOUNT_CODE, REVENUE_ACCOUNT_CODE, tenantId, invoiceNumber);
                return;
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new java.util.ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Legal fees — " + invoiceNumber, amount, null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "Legal fees — " + invoiceNumber, null, amount.subtract(vat)));
            java.util.UUID key = java.util.UUID.randomUUID();
            if (vat.signum() > 0) {
                UUID vatAccountId = findAccountId(accounts, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("legalpractice", "payment-revenue", key), "Legal fees — " + invoiceNumber,
                            "Chart of Accounts is missing account " + VAT_ACCOUNT_CODE + " (output VAT)");
                    return;
                }
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "VAT output — " + invoiceNumber, null, vat));
            }
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Legal fees — " + invoiceNumber, invoiceNumber, "MANUAL", lines);

            // Finance patch F4: own transaction, failures queued in Accounting. No payment record id exists yet, so the key
            // is a fresh id per payment: it makes a retry from the queue safe, but not a second click (see finance backlog).
            JournalEntryResponse entry = accountingFacade.postOnceOrRecord(tenantId,
                    PostingKeys.of("legalpractice", "payment-revenue", key), req);
        } catch (Exception e) {
            log.error("Failed to post GL journal for invoice={} tenant={}: {}",
                    invoiceNumber, tenantId, e.getMessage(), e);
        }
    }

    private UUID findAccountId(List<AccountResponse> accounts, String code) {
        return accounts.stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(AccountResponse::id)
                .findFirst()
                .orElse(null);
    }
}
