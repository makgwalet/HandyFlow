package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateTicketRequest(
        String     channel,          // INTERNAL | HELPDESK (default HELPDESK)
        @NotBlank @Size(max = 200) String requesterName,
                   @Size(max = 254) String requesterEmail,
                   @Size(max = 50) String requesterPhone,
                   UUID   customerId,
        @NotBlank @Size(max = 200) String subject,
        @NotBlank @Size(max = 10000) String description,
                   UUID   categoryId,
                   String priority,
                   UUID   assignedTo,
                   String ticketType,                // default INCIDENT; must be offered by the company's profile
                   String impact,                    // LOW | MEDIUM | HIGH (with urgency, sets the priority)
                   String urgency,
                   @Size(max = 500) String priorityOverrideReason
) {
    /** Original 10-field shape (portal intake and older callers). */
    public CreateTicketRequest(String channel, String requesterName, String requesterEmail, String requesterPhone,
                               UUID customerId, String subject, String description, UUID categoryId,
                               String priority, UUID assignedTo) {
        this(channel, requesterName, requesterEmail, requesterPhone, customerId, subject, description,
                categoryId, priority, assignedTo, null, null, null, null);
    }
}
