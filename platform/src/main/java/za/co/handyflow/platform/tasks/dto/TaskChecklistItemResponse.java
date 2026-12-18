package za.co.handyflow.platform.tasks.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TaskChecklistItemResponse(
        UUID id,
        String text,
        boolean completed,
        int sortOrder,
        Instant createdAt,
        Instant completedAt,
        UUID assigneeId,
        String assigneeName,
        LocalDate dueDate,
        boolean overdue
) {
}
