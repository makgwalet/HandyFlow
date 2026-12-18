package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// The limits below mirror the database (tasks.title VARCHAR(500), priority CHECK,
// estimated_hours NUMERIC(6,2), linked_entity_type VARCHAR(30)) so that bad input is a 400
// with a message, not a constraint violation surfacing as a 500.
public record CreateTaskRequest(
        @NotBlank @Size(max = 500) String title,
        String              description,
        @Pattern(regexp = "LOW|NORMAL|HIGH|URGENT") String priority,   // default NORMAL
        UUID                columnId,          // optional: defaults to the board's first column
        UUID                assigneeId,
        String              assigneeName,      // display name until user lookup is wired
        LocalDate           dueDate,
        @DecimalMin("0") @DecimalMax("9999.99") BigDecimal estimatedHours,
        @Size(max = 30) String linkedEntityType,
        UUID                linkedEntityId,
        @Size(max = 20) List<@Size(max = 100) String> tags,    // optional; cleaned and limited by the service
        @Size(max = 10) String recurrenceUnit,                 // optional: DAY, WEEK or MONTH, with recurrenceEvery; needs a due date
        Integer recurrenceEvery
) {
    /** The shape before repeating tasks existed (does not repeat). */
    public CreateTaskRequest(String title, String description, String priority, UUID columnId, UUID assigneeId, String assigneeName,
                             LocalDate dueDate, BigDecimal estimatedHours, String linkedEntityType, UUID linkedEntityId, List<String> tags) {
        this(title, description, priority, columnId, assigneeId, assigneeName, dueDate, estimatedHours, linkedEntityType, linkedEntityId, tags, null, null);
    }

    /** The shape before tags existed, kept so older callers compile and behave as before (no tags). */
    public CreateTaskRequest(String title, String description, String priority, UUID columnId, UUID assigneeId, String assigneeName,
                             LocalDate dueDate, BigDecimal estimatedHours, String linkedEntityType, UUID linkedEntityId) {
        this(title, description, priority, columnId, assigneeId, assigneeName, dueDate, estimatedHours, linkedEntityType, linkedEntityId, null, null, null);
    }
}
