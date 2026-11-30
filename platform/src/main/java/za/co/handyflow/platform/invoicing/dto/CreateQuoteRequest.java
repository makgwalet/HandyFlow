package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Creates (and, through PUT, replaces) a draft quote. {@code lines} is optional: a request without it makes an empty draft
 * that lines are added to one at a time, as before; a request with it saves the header and every line in one transaction.
 */
public record CreateQuoteRequest(
        // Either customerId OR walkinClientName must be provided
        // Validated in service layer, not here
        UUID customerId,
        @NotBlank(message = "Quote title is required")
        @Size(max = 255)
        String title,
        String notes,
        // Walk-in client fields — only used when customerId is null
        @Size(max = 255)
        String walkinClientName,
        @Email(message = "Invalid email format")
        String walkinClientEmail,
        @Size(max = 50)
        String walkinClientPhone,
        @Valid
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
    /** The shape before currencies. */
    public CreateQuoteRequest(UUID customerId, String title, String notes, String walkinClientName, String walkinClientEmail,
                              String walkinClientPhone, List<AddLineItemRequest> lines, UUID branchId) {
        this(customerId, title, notes, walkinClientName, walkinClientEmail, walkinClientPhone, lines, branchId, null, null);
    }

    /** The shape before branches. */
    public CreateQuoteRequest(UUID customerId, String title, String notes, String walkinClientName, String walkinClientEmail,
                              String walkinClientPhone, List<AddLineItemRequest> lines) {
        this(customerId, title, notes, walkinClientName, walkinClientEmail, walkinClientPhone, lines, null, null, null);
    }

    /** The shape before lines were accepted: callers that build a header only keep compiling. */
    public CreateQuoteRequest(UUID customerId, String title, String notes,
                              String walkinClientName, String walkinClientEmail, String walkinClientPhone) {
        this(customerId, title, notes, walkinClientName, walkinClientEmail, walkinClientPhone, null, null, null, null);
    }
}
