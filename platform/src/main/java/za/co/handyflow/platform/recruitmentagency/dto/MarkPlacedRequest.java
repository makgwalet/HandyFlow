package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record MarkPlacedRequest(@NotNull @jakarta.validation.constraints.Positive BigDecimal offeredSalary) {}