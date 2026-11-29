package za.co.handyflow.platform.accounting.dto;

import jakarta.validation.constraints.NotNull;

public record FinancialYearRequest(@NotNull Integer startMonth) {}
