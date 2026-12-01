package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A job's work plan. {@code looseTasks} are the tasks under no milestone. */
public record PlanResponse(
        int totalTasks, int doneTasks, int progressPercent, boolean editable,
        List<MilestoneView> milestones, List<TaskView> looseTasks
) {
    public record MilestoneView(UUID id, String title, LocalDate dueDate, String status, Instant completedAt, List<TaskView> tasks) {}

    public record TaskView(UUID id, UUID milestoneId, String title, String description, String status, UUID assignedTo,
                           LocalDate dueDate, BigDecimal estimatedHours, Instant completedAt) {}
}
