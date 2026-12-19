package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record InsBrokEndAgreementRequest(@NotNull LocalDate endDate) {}
