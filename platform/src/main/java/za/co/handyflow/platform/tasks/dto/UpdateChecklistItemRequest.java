package za.co.handyflow.platform.tasks.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A null field leaves that value unchanged; the clear flags remove the owner or the date. */
public record UpdateChecklistItemRequest(String text, UUID assigneeId, LocalDate dueDate, boolean clearAssignee, boolean clearDueDate) {
    public UpdateChecklistItemRequest(String text) { this(text, null, null, false, false); }
}
