package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Size;

/** A note kept with a decision, such as who at the client agreed and how. */
public record DecisionRequest(@Size(max = 1000) String note) {}
