package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

/** What a customer sees of an attachment: only files shared with them, no scan or storage detail. */
public record PortalAttachmentDto(UUID id, String fileName, long size, boolean mine, Instant createdAt) {}
