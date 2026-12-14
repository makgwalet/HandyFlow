package za.co.handyflow.platform.supplychain.dto;

import java.time.LocalDate;
import java.util.UUID;

public record CreatePurchaseOrderRequest(
        UUID supplierId,
        UUID deliverToLocation,
        LocalDate orderDate,
        LocalDate requiredByDate,
        String currency,
        String projectRef,
        String notes,
        String internalNotes,
        UUID projectId,
        UUID projectBudgetLineId
) {
    /** Original eight-field form: a purchase order not linked to a project. */
    public CreatePurchaseOrderRequest(UUID supplierId, UUID deliverToLocation, LocalDate orderDate,
                                      LocalDate requiredByDate, String currency, String projectRef,
                                      String notes, String internalNotes) {
        this(supplierId, deliverToLocation, orderDate, requiredByDate, currency, projectRef,
                notes, internalNotes, null, null);
    }
}

