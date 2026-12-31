package za.co.handyflow.platform.trainingprovider.dto;

import java.util.List;
import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record GenerateInvoiceRequest(
        @NotNull LocalDate periodEnd,
        /** Zero-rate or exempt the invoice, with a reason. */
        List<InvoiceVat.Lower> lowerVat
) {}
