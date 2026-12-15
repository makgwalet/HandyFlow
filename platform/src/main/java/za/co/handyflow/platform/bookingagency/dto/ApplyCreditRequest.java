package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** How much of the client's credit on account to use against the invoice (VAT included). */
public record ApplyCreditRequest(@NotNull BigDecimal amount) {}
