package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.fleet.domain.model.FineStage;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The small requests that move a fine along. */
public final class FineActionRequests {
    private FineActionRequests() {}

    public record AssignDriver(@NotNull UUID driverId) {}
    public record Nominate(@NotNull UUID driverId, LocalDate nominatedOn, @Size(max = 100) String reference) {}
    public record MoveStage(@NotNull FineStage stage, LocalDate on, BigDecimal fees) {}
    public record Pay(LocalDate paidOn, BigDecimal amount) {}
    public record Cancel(@NotNull @Size(min = 3, max = 500) String reason) {}
    public record Recovery(boolean recover, BigDecimal recoveredAmount, LocalDate recoveredOn) {}
}
