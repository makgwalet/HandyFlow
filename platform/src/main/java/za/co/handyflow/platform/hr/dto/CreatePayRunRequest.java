package za.co.handyflow.platform.hr.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CreatePayRunRequest(
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        @NotNull LocalDate payDate,
        String notes,
        /** Limits the run to one pay group; blank covers everyone. */
        java.util.UUID payGroupId
) {
    public CreatePayRunRequest(LocalDate periodStart, LocalDate periodEnd, LocalDate payDate, String notes) {
        this(periodStart, periodEnd, payDate, notes, null);
    }
}