package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** mentionIds are the people picked from the mention list; anyone who is not an active user of the company is ignored. */
public record AddTaskCommentRequest(
        @NotBlank @Size(max = 5000) String body,
        @Size(max = 20) List<UUID> mentionIds) {

    public AddTaskCommentRequest(String body) { this(body, null); }
}
