package za.co.handyflow.platform.ap.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.ap.application.internal.ApBillNumbers;
import za.co.handyflow.platform.ap.application.internal.ApCreditNoteService;
import za.co.handyflow.platform.ap.application.internal.ApService;
import za.co.handyflow.platform.ap.dto.CreateApCreditNoteRequest;
import za.co.handyflow.platform.ap.domain.model.ApBill;
import za.co.handyflow.platform.ap.domain.repository.ApBillRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Public entry point for other modules that need to trigger AP's own
 * scheduled operations, or hand off a document into AP's own bill
 * lifecycle. Currently exposes two things: the overdue-bill sweep
 * (BillingScheduler's own reason for reaching in originally), and the
 * Supply Chain -> AP hand-off, per the product owner's own explicit
 * design decision: keep ScSupplierInvoice and ApBill as genuinely
 * separate entities representing different business stages, but build
 * the missing bridge between them rather than leaving two unreconciled
 * records. Deliberately minimal, matching this facade's own original
 * stated philosophy: expose only what's actually needed from outside,
 * not a general-purpose AP API.
 */
@Service
@RequiredArgsConstructor
public class ApFacade {

    private final ApService apService;
    private final ApBillRepository billRepository;
    private final ApCreditNoteService creditNoteService;

    /**
     * Runs the overdue-bill sweep — marks any APPROVED bill whose due date
     * has passed as OVERDUE. Idempotent: an already-OVERDUE bill matches
     * the same query again with no effect, so calling this more than once
     * (or on top of a retried scheduled job) is safe.
     */
    public void markOverdueBills() {
        apService.markOverdueBills();
    }

    /**
     * Creates the AP bill for a Supply Chain invoice that has just been
     * three-way matched and approved — Step 5 of the product owner's own
     * design ("AP handoff... Create ApBill, SOURCE = SUPPLY_CHAIN,
     * SOURCE_REFERENCE = SC-INV-123"). Idempotent by source: if a bill
     * already exists for this exact sourceReference, returns it
     * unchanged rather than creating a duplicate — a retried or
     * re-triggered approval on the Supply Chain side can never create a
     * second financial liability for the same invoice.
     * <p>
     * Starts the new bill at DRAFT — this does NOT auto-approve it. AP's
     * own normal approval workflow owns everything from here, matching
     * "AP owns payment lifecycle from here" exactly — the hand-off's job
     * is only to get the liability correctly represented in AP, not to
     * fast-track it past AP's own controls.
     */
    @Transactional
    public ApBill createBillFromSupplyChainInvoice(TenantId tenantId, UUID supplierId, String supplierName,
                                                    String sourceReference, LocalDate billDate, LocalDate dueDate,
                                                    BigDecimal amount, BigDecimal vatAmount, UUID createdBy) {
        return createBillFromSupplyChainInvoice(tenantId, supplierId, supplierName, sourceReference, billDate, dueDate,
                amount, vatAmount, createdBy, null, null);
    }

    /**
     * As above, and when the order was charged to a project the new bill is charged to the same project and budget line.
     *
     * @param supplierId the Supply Chain supplier. Not kept on the bill, which has no place for it yet (docs/ap/SUPPLIER_RECORDS.md)
     */
    @Transactional
    public ApBill createBillFromSupplyChainInvoice(TenantId tenantId, UUID supplierId, String supplierName,
                                                    String sourceReference, LocalDate billDate, LocalDate dueDate,
                                                    BigDecimal amount, BigDecimal vatAmount, UUID createdBy,
                                                    UUID projectId, UUID projectBudgetLineId) {
        return billRepository.findBySource(tenantId, "SUPPLY_CHAIN", sourceReference)
                .orElseGet(() -> {
                    // "SC-" shows in AP's list where the bill came from, and keeps it apart from a bill of the same supplier typed in by hand.
                    String billNumber = "SC-" + sourceReference;
                    ApBillNumbers.requireFree(billRepository, tenantId, supplierName, billNumber, null);
                    ApBill created = ApBill.createFromSupplyChain(tenantId, supplierName,
                            billNumber, billDate, dueDate, amount, vatAmount, sourceReference, createdBy);
                    if (projectId != null && projectBudgetLineId != null) created.assignProject(projectId, projectBudgetLineId);
                    return billRepository.save(created);
                });
    }

    /**
     * Fuel -> AP hand-off for an approved supplier invoice. Returns only the bill id, so Fuel never touches AP's entities.
     * Idempotent by (FUEL, sourceReference): a retry returns the existing bill rather than a second liability.
     * Starts at DRAFT; AP's own approval and payment controls apply from here.
     */
    @Transactional
    public UUID createBillFromFuelInvoice(TenantId tenantId, String supplierName, String sourceReference, String billNumber,
                                          LocalDate billDate, LocalDate dueDate, BigDecimal amountExVat, BigDecimal vatAmount, UUID createdBy) {
        return billRepository.findBySource(tenantId, "FUEL", sourceReference)
                .orElseGet(() -> {
                    ApBillNumbers.requireFree(billRepository, tenantId, supplierName, billNumber, null);
                    return billRepository.save(ApBill.createFromSource(tenantId, "FUEL", "FUEL", supplierName, billNumber, billDate, dueDate,
                            amountExVat, vatAmount, "Fuel supplier invoice " + billNumber, sourceReference, createdBy));
                })
                .getId();
    }

    /**
     * Before Fuel hands an invoice over: is the same supplier invoice already in AP, typed in by hand? Looks for a bill of
     * this supplier with the invoice's own number, or for the same total within ten days. A bill that came from Fuel is not a duplicate.
     * Returns that bill's number, or null when there is none.
     */
    @Transactional(readOnly = true)
    public String findPossibleDuplicateOfFuelInvoice(TenantId tenantId, String supplierName, String invoiceNumber,
                                                     LocalDate billDate, BigDecimal totalAmount) {
        if (invoiceNumber != null && !billRepository.findLiveWithNumber(tenantId, supplierName, invoiceNumber).isEmpty()) return invoiceNumber;
        return billRepository.findPossibleDuplicates(tenantId, supplierName, totalAmount, billDate.minusDays(10), billDate.plusDays(10)).stream()
                .filter(b -> !"FUEL".equals(b.getSourceType()))
                .map(ApBill::getBillNumber).findFirst().orElse(null);
    }

    /**
     * Supply Chain -> AP hand-off for a supplier's credit note (a return or claim that the supplier has agreed to credit).
     * The credit note goes through AP's own capture and approval, so it is issued, and applied to the bill, only once AP's
     * controls allow. {@code billId} is used only if AP would accept a credit against that bill (approved or later);
     * otherwise the credit is captured against the supplier alone. Returns the AP credit note id. AP refuses a duplicate
     * number for the same supplier, and a supplier it has no bills from, with a 4xx the caller passes on.
     */
    @Transactional
    public UUID captureSupplierCreditNote(TenantId tenantId, String creditNoteNumber, String supplierName, UUID billId,
                                          LocalDate creditDate, String reason, BigDecimal amountExclVat, BigDecimal vatAmount, UUID createdBy) {
        UUID usable = null;
        if (billId != null) {
            usable = billRepository.findByIdAndTenantId(billId, tenantId)
                    .filter(b -> !java.util.Set.of("DRAFT", "REJECTED", "CANCELLED", "SECOND_APPROVAL").contains(b.getStatus()))
                    .map(ApBill::getId).orElse(null);
        }
        return creditNoteService.create(tenantId, new CreateApCreditNoteRequest(creditNoteNumber, supplierName, usable, "OTHER",
                creditDate, reason, amountExclVat, vatAmount), createdBy).id();
    }

    /**
     * Insurance -> AP hand-off for a premium that is to be paid through Accounts Payable. Returns the bill's id and number so Insurance
     * never touches AP's entities. Idempotent by (INSURANCE, sourceReference). Starts at DRAFT; AP's own approval and payment controls
     * apply from here. No VAT is added: insurance premiums are entered as the total payable.
     */
    @Transactional
    public BillRef createBillFromInsurancePremium(TenantId tenantId, String insurerName, String sourceReference, String billNumber,
                                                  LocalDate billDate, LocalDate dueDate, BigDecimal amount, String description, UUID createdBy) {
        ApBill bill = billRepository.findBySource(tenantId, "INSURANCE", sourceReference)
                .orElseGet(() -> {
                    ApBillNumbers.requireFree(billRepository, tenantId, insurerName, billNumber, null);
                    return billRepository.save(ApBill.createFromSource(tenantId, "INSURANCE", "INSURANCE", insurerName, billNumber, billDate, dueDate,
                            amount, BigDecimal.ZERO, description, sourceReference, createdBy));
                });
        return new BillRef(bill.getId(), bill.getBillNumber());
    }

    public record BillRef(UUID id, String number) {}

    /** Status of each bill among {@code ids} that exists for this tenant (DRAFT, APPROVED, PAID ...). Missing ids are absent. */
    @Transactional(readOnly = true)
    public java.util.Map<UUID, String> billStatuses(TenantId tenantId, java.util.Collection<UUID> ids) {
        java.util.Map<UUID, String> out = new java.util.HashMap<>();
        for (UUID id : ids) billRepository.findByIdAndTenantId(id, tenantId).ifPresent(b -> out.put(id, b.getStatus()));
        return out;
    }
}
