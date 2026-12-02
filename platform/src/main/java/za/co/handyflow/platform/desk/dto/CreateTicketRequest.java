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
                   UUID   assignedTo
) {}
