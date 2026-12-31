package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** extraLines is optional: one-off lines added to this invoice (setup fee, call-out, discount as a negative price). */
public record GenerateRetainerInvoiceRequest(
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        @NotNull LocalDate invoiceDate,
        @NotNull LocalDate dueDate,
        /** Only for a company whose VAT setting does not count in every module yet; ignored otherwise. Kept for one release. */
        boolean includeVat,
        List<ExtraLineRequest> extraLines,
        /** Zero-rate or exempt lines, by the number they have in the preview (extra lines come after those), with a reason. */
        List<za.co.handyflow.platform.shared.InvoiceVat.Lower> lowerVat
) {
    public record ExtraLineRequest(String description, BigDecimal quantity, BigDecimal unitPrice) {}
}
