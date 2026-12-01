package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.UUID;

public record EnquiryResponse(
        UUID id, UUID customerId, String contactName, String contactEmail, String contactPhone,
        String subject, String jobType, String message, String source, String status,
        String lostReason, UUID jobId, Instant createdAt, Instant updatedAt
) {}
