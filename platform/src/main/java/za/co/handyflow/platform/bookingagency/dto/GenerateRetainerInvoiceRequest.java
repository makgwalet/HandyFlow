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
        boolean includeVat,
        List<ExtraLineRequest> extraLines
) {
    public record ExtraLineRequest(String description, BigDecimal quantity, BigDecimal unitPrice) {}
}
