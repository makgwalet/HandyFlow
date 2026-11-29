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
        @Valid
        @NotEmpty(message = "Add at least one line item")
        @Size(max = 200, message = "A document can have at most 200 lines")
        List<AddLineItemRequest> lines
) {}
