package za.co.handyflow.platform.tasks.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A new checklist item. The owner and due date are optional. */
public record AddChecklistItemRequest(String text, UUID assigneeId, LocalDate dueDate) {
    public AddChecklistItemRequest(String text) { this(text, null, null); }
}
