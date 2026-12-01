package za.co.handyflow.platform.compliancetender.dto;

import java.time.Instant;
import java.util.UUID;

public record TenderSubmissionResponse(UUID id, UUID tenderId, UUID packageId, Integer packageVersionNo, String packageHash, String method, String destination,
                                       Instant submittedAt, String submittedByName, String confirmationNumber, String status, boolean hasReceipt,
                                       Instant receiptConfirmedAt, String failureReason) {}
