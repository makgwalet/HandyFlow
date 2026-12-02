package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CreateAgencyInvoiceRequest(
        @NotNull LocalDate invoiceDate,
        /** Optional: when left out, the client's agreement payment terms apply (else 30 days). */
        LocalDate dueDate,
        boolean includeVat
) {}