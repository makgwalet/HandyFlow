package za.co.handyflow.platform.accountant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PortalResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8) String newPassword) {
}
