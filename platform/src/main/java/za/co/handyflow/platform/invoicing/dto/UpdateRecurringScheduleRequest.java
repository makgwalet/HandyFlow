package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** The parts of a running schedule that can be changed. Send all of them: a missing end date means "run forever". */
public record UpdateRecurringScheduleRequest(
        @NotBlank @Size(max = 255) String title,
        String notes,
        Instant endDate,
        @Size(max = 255) String walkinClientName,
        String walkinClientEmail,
        @Size(max = 50) String walkinClientPhone,
        Boolean reviewBeforeIssue   // null = leave as it is
) {
    /** The request as it was before the review option. */
    public UpdateRecurringScheduleRequest(String title, String notes, Instant endDate, String walkinClientName, String walkinClientEmail, String walkinClientPhone) {
        this(title, notes, endDate, walkinClientName, walkinClientEmail, walkinClientPhone, null);
    }
}
