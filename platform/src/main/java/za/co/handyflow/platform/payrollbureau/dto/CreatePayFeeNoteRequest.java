package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public record CreatePayFeeNoteRequest(
        @NotNull UUID payRunId,
        @NotNull LocalDate invoiceDate,
        @NotNull LocalDate dueDate,
        /** Only for a company whose VAT setting does not count in every module yet; ignored otherwise. Kept for one release. */
        boolean includeVat,
        /** Zero-rate or exempt lines (1 is the run, then the fixed charges), with a reason. */
        java.util.List<za.co.handyflow.platform.shared.InvoiceVat.Lower> lowerVat
) {}