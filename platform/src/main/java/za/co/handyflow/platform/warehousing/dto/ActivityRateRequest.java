package za.co.handyflow.platform.warehousing.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ActivityRateRequest(@NotNull String eventType, @NotNull BigDecimal unitPrice, @NotNull LocalDate effectiveFrom, String note) {}
