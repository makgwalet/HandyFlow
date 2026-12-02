package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

public record ApprovalQueueItem(UUID ticketId, String ticketNumber, String subject, String requesterName,
                                String itemName, Instant createdAt) {}
