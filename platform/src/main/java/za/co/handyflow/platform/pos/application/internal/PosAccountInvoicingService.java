package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoice;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceLine;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.AccountInvoiceRow;
import za.co.handyflow.platform.pos.dto.AccountInvoiceStatus;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * A3: a sale on account becomes a DRAFT invoice in Invoicing. Nothing is issued here.
 * Not transactional: each step commits on its own, one caller wins the claim, and an invoice that was made but could not be linked
 * is never made again. A failed invoice never undoes the sale; it stays on the list to retry. Same pattern as Fuel's tab invoicing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PosAccountInvoicingService {

    private final PosTransactionRepository sales;
    private final PosTransactionItemRepository items;
    private final PosAccountInvoicingTx tx;
    private final PosSettingsService settings;
    private final InvoicingFacade invoicing;

    /** Called right after a sale is stored. Does nothing unless the setting is on, and never throws: the sale is already done. */
    public void afterSale(TenantId tenantId, UUID saleId) {
        try {
            if (!settings.invoiceAccountSales(tenantId)) return;
            PosTransaction t = sales.findByIdAndTenantId(saleId, tenantId).orElse(null);
            if (t == null || !PosAccountInvoiceRules.eligible(t.getPaymentMethod(), t.getStatus(), t.getOriginalTransactionId() != null, t.getCustomerId() != null)) return;
            invoice(tenantId, saleId);
        } catch (RuntimeException e) {
            log.warn("Automatic invoice for sale {} did not complete: {}", saleId, e.getMessage());
        }
    }

    /** Makes (or retries) the draft invoice for one sale. Throws a message the person can read; the sale itself is never changed. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AccountInvoiceRow invoice(TenantId tenantId, UUID saleId) {
        PosTransaction t = sales.findByIdAndTenantId(saleId, tenantId).orElseThrow(() -> new ResourceNotFoundException("Sale", saleId.toString()));
        if (!PosAccountInvoiceRules.eligible(t.getPaymentMethod(), t.getStatus(), t.getOriginalTransactionId() != null, true)) throw new BusinessException(PosAccountInvoiceRules.NOT_ELIGIBLE);
        if (t.getCustomerId() == null) throw new BusinessException(PosAccountInvoiceRules.NO_CUSTOMER);
        var saleLines = items.findByTransactionId(saleId).stream()
                .map(i -> new PosAccountInvoiceRules.SaleLine(i.getItemName(), i.getQty(), i.getUnitPrice(), i.getDiscountAmount(),
                        i.getVatRate(), i.getVatAmount(), i.getLineTotal(), i.isPriceIncludesVat())).toList();
        tx.claim(tenantId, saleId);
        var plan = PosAccountInvoiceRules.plan(saleLines, t.getTotalAmount());
        if (!plan.ok()) {
            tx.fail(tenantId, saleId, plan.problem());
            throw new BusinessException(plan.problem());
        }
        InvoicingFacade.DraftInvoiceResult made;
        try {
            List<DraftInvoiceLine> lines = plan.lines().stream()
                    .map(l -> new DraftInvoiceLine(l.description(), "each", l.quantity(), l.unitNet(), l.vatRate())).toList();
            made = invoicing.createDraftInvoice(tenantId, new DraftInvoice(t.getCustomerId(), "Sale on account " + t.getTransactionNumber(),
                    "POS sale " + t.getTransactionNumber(), null, lines));
        } catch (RuntimeException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Invoice for sale {} failed: {}", saleId, why);
            tx.fail(tenantId, saleId, why);
            throw new BusinessException("The invoice could not be created: " + why + " The sale stays on the list to retry.");
        }
        try {
            tx.link(tenantId, saleId, made.id(), made.invoiceNumber(), PosAccountInvoiceRules.totalNote(made.total(), t.getTotalAmount()));
        } catch (RuntimeException e) {
            log.error("Invoice {} was created but could not be linked to sale {}", made.invoiceNumber(), saleId, e);
            try {
                tx.notLinked(tenantId, saleId, made.id(), made.invoiceNumber(), e.getMessage());
            } catch (RuntimeException again) {
                log.error("Could not record the failed link for sale {} either: {}", saleId, again.getMessage());
            }
            throw new BusinessException("Invoice " + made.invoiceNumber() + " was created in Invoicing but could not be linked to this sale. Do not invoice it again.");
        }
        return row(sales.findByIdAndTenantId(saleId, tenantId).orElse(t));
    }

    /** Sales on account with no finished invoice, newest first (at most 200). */
    @Transactional(readOnly = true)
    public List<AccountInvoiceRow> needingInvoice(TenantId tenantId) {
        return sales.findAccountSalesNeedingInvoice(tenantId, PageRequest.of(0, 200)).stream().map(PosAccountInvoicingService::row).toList();
    }

    /**
     * A4: where this sale's invoice stands, read from Invoicing now. Changes nothing. A sale with no linked invoice answers with its own state only;
     * if Invoicing cannot be read the link is still returned with a note, never an error.
     */
    @Transactional(readOnly = true)
    public AccountInvoiceStatus status(TenantId tenantId, UUID saleId) {
        PosTransaction t = sales.findByIdAndTenantId(saleId, tenantId).orElseThrow(() -> new ResourceNotFoundException("Sale", saleId.toString()));
        if (t.getInvoiceId() == null) {
            return new AccountInvoiceStatus(t.getId(), t.getTransactionNumber(), t.getInvoiceState(), t.getInvoiceNumber(), null, null, null, null, null, t.getInvoiceError());
        }
        try {
            var found = invoicing.findInvoiceSummaries(tenantId, List.of(t.getInvoiceId())).stream().findFirst().orElse(null);
            if (found == null) {
                return new AccountInvoiceStatus(t.getId(), t.getTransactionNumber(), t.getInvoiceState(), t.getInvoiceNumber(), null, null, null, null, null,
                        "The invoice could not be found in Invoicing. It may have been deleted there.");
            }
            return new AccountInvoiceStatus(t.getId(), t.getTransactionNumber(), t.getInvoiceState(), found.invoiceNumber(), found.status(), found.total(),
                    found.amountPaid(), found.creditedAmount(), PosAccountInvoiceRules.owing(found.total(), found.amountPaid(), found.creditedAmount()), null);
        } catch (RuntimeException e) {
            return new AccountInvoiceStatus(t.getId(), t.getTransactionNumber(), t.getInvoiceState(), t.getInvoiceNumber(), null, null, null, null, null,
                    "Invoicing could not be read just now. Try again.");
        }
    }

    static AccountInvoiceRow row(PosTransaction t) {
        return new AccountInvoiceRow(t.getId(), t.getTransactionNumber(), t.getCreatedAt(), t.getCustomerId(), t.getCustomerName(),
                t.getTotalAmount(), t.getInvoiceState(), t.getInvoiceNumber(), t.getInvoiceError());
    }
}
