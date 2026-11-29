package za.co.handyflow.platform.accounting.dto;

import java.time.Instant;
import java.util.UUID;

public record JournalAttachmentResponse(UUID id, String fileName, String contentType, long sizeBytes, UUID uploadedBy, Instant uploadedAt) {}
