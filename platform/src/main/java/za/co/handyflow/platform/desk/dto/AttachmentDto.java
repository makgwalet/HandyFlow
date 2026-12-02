package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

/** A ticket attachment as staff see it. */
public record AttachmentDto(UUID id, String fileName, String contentType, long size, String uploadedBy,
                            String uploadedByType, boolean shared, String scanStatus, Instant createdAt) {}
