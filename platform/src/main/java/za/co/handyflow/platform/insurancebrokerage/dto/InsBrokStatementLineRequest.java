package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** One line of an insurer statement. A negative amount is a charge back. */
public record InsBrokStatementLineRequest(
        @Size(max = 60) String policyNumber,
        @Size(max = 200) String description,
        @NotNull BigDecimal amount) {}
