package za.co.handyflow.platform.bookkeeping.dto;

import java.util.List;
import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record GenerateBkInvoiceRequest(@NotNull LocalDate periodStart, @NotNull LocalDate periodEnd,
        /** Zero-rate or exempt the invoice, with a reason. */ List<InvoiceVat.Lower> lowerVat) {}
