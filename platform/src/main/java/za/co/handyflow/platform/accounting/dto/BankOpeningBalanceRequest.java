package za.co.handyflow.platform.accounting.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BankOpeningBalanceRequest(@NotNull BigDecimal amount, LocalDate asAt) {}
