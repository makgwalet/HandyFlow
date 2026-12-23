package za.co.handyflow.platform.warehousing.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ActivityChargeRequest(@NotNull String description, @NotNull BigDecimal quantity, @NotNull BigDecimal unitPrice, @NotNull LocalDate eventDate) {}
