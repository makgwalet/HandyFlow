package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record EnquiryRequest(
        UUID customerId,
        @NotBlank @Size(max = 255) String contactName,
        @Email @Size(max = 255) String contactEmail,
        @Size(max = 50) String contactPhone,
        @NotBlank @Size(max = 255) String subject,
        String jobType,
        @Size(max = 8000) String message,
        @Size(max = 50) String source
) {}
