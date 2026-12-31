package za.co.handyflow.platform.recruitmentagency.dto;

import java.util.List;
import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CreateAgencyInvoiceRequest(
        @NotNull LocalDate invoiceDate,
        /** Optional: when left out, the client's agreement payment terms apply (else 30 days). */
        LocalDate dueDate,
        /** Only for a company whose VAT setting does not count in every module yet; ignored otherwise. Kept for one release. */
        boolean includeVat,
        /** Zero-rate or exempt the invoice, with a reason. */
        List<InvoiceVat.Lower> lowerVat
) {}