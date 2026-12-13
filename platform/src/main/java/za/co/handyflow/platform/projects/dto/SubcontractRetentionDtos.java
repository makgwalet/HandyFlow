package za.co.handyflow.platform.projects.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Retention held on a subcontract order and its releases. */
public final class SubcontractRetentionDtos {
    private SubcontractRetentionDtos() {}

    public record ReleaseRequest(@NotNull BigDecimal amount, BigDecimal vatAmount, LocalDate releaseDate, @NotBlank @Size(max = 500) String reason) {}

    public record ReleaseView(UUID id, int releaseNumber, BigDecimal amount, BigDecimal vatAmount, LocalDate releaseDate, String reason,
                              String billNumber, String createdByName) {}

    /** {@code held} is the retention on the last certified or billed claim; {@code available} is what is still to be released. */
    public record RetentionView(UUID orderId, String orderLabel, BigDecimal held, BigDecimal released, BigDecimal available, List<ReleaseView> releases) {}
}
