package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

/** How and where the tender was handed in. {@code submittedAt} defaults to now when left out. */
public record RecordTenderSubmissionRequest(@NotBlank String method, @NotBlank String destination, Instant submittedAt, String confirmationNumber) {}
