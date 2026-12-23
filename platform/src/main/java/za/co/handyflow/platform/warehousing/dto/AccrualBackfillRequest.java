package za.co.handyflow.platform.warehousing.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record AccrualBackfillRequest(@NotNull LocalDate from, @NotNull LocalDate to) {}
