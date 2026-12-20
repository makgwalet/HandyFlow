package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.UUID;

/** Emails and reminders (PR-5). */
public final class CommsDtos {
    private CommsDtos() {}

    public record CommsSettings(boolean remindersEnabled, String reminderSteps, boolean digestEnabled, String notifyEmail, String replyToEmail) {}

    public record CommsSettingsRequest(@NotNull Boolean remindersEnabled, @Size(max = 40) String reminderSteps, @NotNull Boolean digestEnabled,
                                       @Size(max = 200) String notifyEmail, @Size(max = 200) String replyToEmail) {}

    public record MessageRow(UUID id, String kind, String subject, String toEmail, String status, String error, LocalDateTime at) {}

    public record RunResult(int sent, int skipped, int failed) {}
}
