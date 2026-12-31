package za.co.handyflow.platform.warehousing.dto;

import java.util.List;
import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record GenerateInvoiceRequest(@NotNull LocalDate periodEnd,
        /** Zero-rate or exempt a line (1 is storage, 2 is handling), with a reason. */ List<InvoiceVat.Lower> lowerVat) {}
