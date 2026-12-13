package za.co.handyflow.platform.projects;

import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What Projects needs from Accounts payable to bill a certified subcontractor claim. AP implements it; Projects does not depend on AP. */
public interface SubcontractBilling {

    record BillRef(UUID id, String number) {}

    /**
     * Creates a DRAFT bill, charged to the project and budget line, that AP's own approval flow then handles. Safe to repeat: the same
     * {@code sourceReference} returns the bill already made.
     */
    BillRef createDraftBill(TenantId tenantId, String supplierName, String sourceReference, String billNumber, String description,
                            LocalDate billDate, LocalDate dueDate, BigDecimal amountExVat, BigDecimal vatAmount,
                            UUID projectId, UUID budgetLineId, UUID createdBy);
}
