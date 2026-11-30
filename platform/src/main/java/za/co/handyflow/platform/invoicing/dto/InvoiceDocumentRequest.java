package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** A draft invoice written directly, header and lines together (POST to create, PUT to replace a draft). */
public record InvoiceDocumentRequest(
        UUID customerId,
        @NotBlank(message = "Invoice title is required")
        @Size(max = 255)
        String title,
        String notes,
        @Size(max = 255)
        String walkinClientName,
        @Email(message = "Invalid email format")
        String walkinClientEmail,
        @Size(max = 50)
        String walkinClientPhone,
        /** A walk-in customer's address (one line per row), printed on the invoice and needed for a tax invoice above R 5,000. */
        @Size(max = 500, message = "The address can be at most 500 characters")
        String walkinClientAddress,
        /** The customer's purchase order number or other reference, printed on the invoice. */
        @Size(max = 100, message = "The customer reference can be at most 100 characters")
        String customerReference,
        @Valid
        @NotEmpty(message = "Add at least one line item")
        @Size(max = 200, message = "A document can have at most 200 lines")
        List<AddLineItemRequest> lines,
        /** The branch whose number series and access apply; empty is the company's main series. */
        UUID branchId,
        /** A foreign currency code (such as USD) when the line prices are in that currency; empty or ZAR is rand. */
        @Size(max = 3)
        String currency,
        /** Rand per one unit of the foreign currency; needed with a foreign currency. */
        java.math.BigDecimal exchangeRate
) {
    /** Without a currency. */
    public InvoiceDocumentRequest(UUID customerId, String title, String notes, String walkinClientName, String walkinClientEmail,
                                  String walkinClientPhone, String walkinClientAddress, String customerReference, List<AddLineItemRequest> lines, UUID branchId) {
        this(customerId, title, notes, walkinClientName, walkinClientEmail, walkinClientPhone, walkinClientAddress, customerReference, lines, branchId, null, null);
    }

    /** Without a branch. */
    public InvoiceDocumentRequest(UUID customerId, String title, String notes, String walkinClientName, String walkinClientEmail,
                                  String walkinClientPhone, String walkinClientAddress, String customerReference, List<AddLineItemRequest> lines) {
        this(customerId, title, notes, walkinClientName, walkinClientEmail, walkinClientPhone, walkinClientAddress, customerReference, lines, null, null, null);
    }
}
