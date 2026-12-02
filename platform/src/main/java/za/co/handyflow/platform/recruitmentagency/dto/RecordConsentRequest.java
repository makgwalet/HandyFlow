package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record RecordConsentRequest(
        @NotBlank String purpose,
        @NotBlank String source,
        @NotNull LocalDate grantedOn,
        LocalDate expiresOn,
        @Size(max = 300) String reference
) {}
