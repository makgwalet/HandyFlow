package za.co.handyflow.platform.agriculture.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The bodies of the job card routes. Limits that matter are enforced again in AgJobCardRules. */
public final class JobCardRequests {

    private JobCardRequests() {}

    public record Create(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String instructions,
            String taskType,
            String priority,
            LocalDate dueDate,
            UUID productionAreaId,
            UUID groupId,
            UUID cropCycleId,
            UUID assignedTo,
            @Size(max = 50) List<@Size(max = 300) String> checklist) {}

    public record Update(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String instructions,
            String taskType,
            String priority,
            LocalDate dueDate,
            UUID productionAreaId,
            UUID groupId,
            UUID cropCycleId) {}

    public record Assign(@NotNull UUID userId) {}

    /** The worker's own words on handing in; may be empty. */
    public record Submit(@Size(max = 500) String note) {}

    /** The reason for sending a card back or cancelling it. */
    public record Reason(@NotBlank @Size(max = 500) String reason) {}

    public record AddItem(@NotBlank @Size(max = 300) String text) {}

    public record TickItem(@NotNull Boolean done) {}

    public record AddTime(@NotNull LocalDate workDate, @NotNull BigDecimal hours, @Size(max = 500) String note) {}
}
