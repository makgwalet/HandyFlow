package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record InsBrokStatementRequest(
        @NotNull UUID insurerId,
        @NotBlank @Size(max = 60) String reference,
        @NotNull LocalDate statementDate,
        LocalDate periodFrom,
        LocalDate periodTo) {}
