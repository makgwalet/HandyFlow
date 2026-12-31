package za.co.handyflow.platform.ap.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.ap.domain.model.ApBill;
import za.co.handyflow.platform.ap.domain.repository.ApBillRepository;
import za.co.handyflow.platform.projects.SubcontractBilling;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Makes the draft AP bill for a certified subcontractor claim. The bill is never approved here: AP's own controls apply. */
@Component
@RequiredArgsConstructor
public class SubcontractBillingImpl implements SubcontractBilling {

    private final ApBillRepository bills;

    @Override
    @Transactional
    public BillRef createDraftBill(TenantId tenantId, String supplierName, String sourceReference, String billNumber, String description,
                                   LocalDate billDate, LocalDate dueDate, BigDecimal amountExVat, BigDecimal vatAmount,
                                   UUID projectId, UUID budgetLineId, UUID createdBy) {
        ApBill bill = bills.findBySource(tenantId, "SUBCONTRACT", sourceReference).orElseGet(() -> {
            ApBillNumbers.requireFree(bills, tenantId, supplierName, billNumber, null);
            ApBill b = ApBill.createFromSource(tenantId, "SUBCONTRACT", "OTHER", supplierName, billNumber, billDate, dueDate,
                    amountExVat, vatAmount == null ? BigDecimal.ZERO : vatAmount, description, sourceReference, createdBy);
            b.assignProject(projectId, budgetLineId);
            return bills.save(b);
        });
        return new BillRef(bill.getId(), bill.getBillNumber());
    }
}
