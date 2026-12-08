package za.co.handyflow.platform.accountant.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record PortalForgotPasswordRequest(@NotBlank @Email String email) {
}
