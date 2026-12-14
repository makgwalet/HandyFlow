package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateBookAgencyProfileRequest(
        @NotBlank String agencyName,
        String registrationNumber,
        String email,
        String phone,
        String physicalAddress,
        String logoUrl,
        @jakarta.validation.constraints.Size(max = 20) String vatNumber,
        @jakarta.validation.constraints.Size(max = 100) String bankName,
        @jakarta.validation.constraints.Size(max = 150) String bankAccountHolder,
        @jakarta.validation.constraints.Size(max = 40) String bankAccountNumber,
        @jakarta.validation.constraints.Size(max = 20) String bankBranchCode,
        @jakarta.validation.constraints.Size(max = 1000) String invoiceTerms
) {}