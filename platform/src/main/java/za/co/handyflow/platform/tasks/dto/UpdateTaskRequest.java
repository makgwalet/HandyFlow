package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A null field means "leave unchanged". To REMOVE a value, set the matching clear flag (a plain
 * null cannot tell "no change" from "remove it"). Omitted flags default to false, so existing
 * clients keep their current behaviour.
 */
public record UpdateTaskRequest(
        @Size(min = 1, max = 500) String title,
        String              description,
        @Pattern(regexp = "LOW|NORMAL|HIGH|URGENT") String priority,
        UUID                assigneeId,
        String              assigneeName,
        LocalDate           dueDate,
        @DecimalMin("0") @DecimalMax("9999.99") BigDecimal estimatedHours,
        @Size(max = 30) String linkedEntityType,
        UUID                linkedEntityId,
        boolean             clearAssignee,
        boolean             clearDueDate,
        boolean             clearDescription,
        boolean             clearEstimatedHours,
        boolean             clearLink,
        @Size(max = 20) List<@Size(max = 100) String> tags,  // null leaves tags as they are; an empty list removes them all
        @Size(max = 10) String recurrenceUnit,               // with recurrenceEvery sets how the task repeats; needs a due date
        Integer recurrenceEvery,
        boolean clearRecurrence                              // makes the task stop repeating
) {
    /** The shape before repeating tasks existed (repeat setting unchanged). */
    public UpdateTaskRequest(String title, String description, String priority, UUID assigneeId, String assigneeName, LocalDate dueDate,
                             BigDecimal estimatedHours, String linkedEntityType, UUID linkedEntityId, boolean clearAssignee,
                             boolean clearDueDate, boolean clearDescription, boolean clearEstimatedHours, boolean clearLink, List<String> tags) {
        this(title, description, priority, assigneeId, assigneeName, dueDate, estimatedHours, linkedEntityType, linkedEntityId,
                clearAssignee, clearDueDate, clearDescription, clearEstimatedHours, clearLink, tags, null, null, false);
    }

    /** The shape before tags existed (tags left unchanged). */
    public UpdateTaskRequest(String title, String description, String priority, UUID assigneeId, String assigneeName, LocalDate dueDate,
                             BigDecimal estimatedHours, String linkedEntityType, UUID linkedEntityId, boolean clearAssignee,
                             boolean clearDueDate, boolean clearDescription, boolean clearEstimatedHours, boolean clearLink) {
        this(title, description, priority, assigneeId, assigneeName, dueDate, estimatedHours, linkedEntityType, linkedEntityId,
                clearAssignee, clearDueDate, clearDescription, clearEstimatedHours, clearLink, null, null, null, false);
    }
}
