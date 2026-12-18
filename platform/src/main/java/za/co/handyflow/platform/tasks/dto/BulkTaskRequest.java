package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One change applied to several tasks. action is ASSIGN (assigneeId, or none to unassign), PRIORITY, DUE_DATE (dueDate, or none to clear),
 * MOVE (columnId, placed at the end of that column) or ADD_TAG. Only the field the action needs is read.
 */
public record BulkTaskRequest(
        @NotEmpty @Size(max = 100) List<UUID> taskIds,
        @Size(max = 20) String action,
        UUID assigneeId,
        @Size(max = 10) String priority,
        LocalDate dueDate,
        UUID columnId,
        @Size(max = 100) String tag
) {}
