package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.Size;

/** Sets a ticket's type, impact, urgency and (optionally) a manual priority with the reason. */
public record ClassifyTicketRequest(
        String ticketType,
        String impact,
        String urgency,
        String priority,
        @Size(max = 500) String overrideReason
) {}
