package za.co.handyflow.platform.accounting.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateAccountRequest(
        @NotBlank String accountCode,
        @NotBlank String accountName,
        @NotBlank String accountType,
        String accountSubtype,
        String description
) {}
