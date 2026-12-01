package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Size;

/** What the client asked to change; optional. */
public record RevisionRequest(@Size(max = 1000) String reason) {}
