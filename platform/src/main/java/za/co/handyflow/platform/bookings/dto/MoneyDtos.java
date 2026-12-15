package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** Raising invoices from bookings. */
public final class MoneyDtos {

    private MoneyDtos() {}

    /** {@code noShowFee} is only used for a no-show booking; ignored for a completed one. */
    public record InvoiceRequest(@DecimalMin("0.00") @DecimalMax("1000000.00") BigDecimal noShowFee) {}

    public record InvoiceResponse(UUID invoiceId, String invoiceNumber, BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total) {}

    public record LinkCustomerRequest(@NotNull UUID customerId) {}

    public record MoneySettings(boolean pricesIncludeVat) {}
}
