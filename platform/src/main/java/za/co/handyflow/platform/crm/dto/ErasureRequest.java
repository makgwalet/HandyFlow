package za.co.handyflow.platform.crm.dto;

import jakarta.validation.constraints.NotBlank;

/** confirmName must be the customer's current name, typed by the person erasing the record. */
public record ErasureRequest(@NotBlank String confirmName) {}
