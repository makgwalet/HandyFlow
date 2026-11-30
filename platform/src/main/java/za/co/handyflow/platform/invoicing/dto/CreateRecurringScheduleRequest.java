package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record CreateRecurringScheduleRequest(
        // Either customerId OR walkinClientName — validated in service
        UUID customerId,

        @NotBlank @Size(max = 255)
        String title,

        String notes,

        @NotNull
        String frequency,            // DAILY | WEEKLY | MONTHLY | CUSTOM

        Integer frequencyDay,        // day-of-month for MONTHLY, day-of-week for WEEKLY
        Integer customIntervalDays,  // required when frequency = CUSTOM

        @NotNull
        Instant startDate,

        Instant endDate,             // null = run forever

        // Walk-in fields
        @Size(max = 255) String walkinClientName,
        String walkinClientEmail,
        @Size(max = 50)  String walkinClientPhone,

        // true = each invoice is left as a draft for review instead of being issued and emailed; null = false
        Boolean reviewBeforeIssue
) {
    /** The request as it was before the review option. */
    public CreateRecurringScheduleRequest(UUID customerId, String title, String notes, String frequency, Integer frequencyDay,
                                          Integer customIntervalDays, Instant startDate, Instant endDate,
                                          String walkinClientName, String walkinClientEmail, String walkinClientPhone) {
        this(customerId, title, notes, frequency, frequencyDay, customIntervalDays, startDate, endDate,
                walkinClientName, walkinClientEmail, walkinClientPhone, null);
    }
}