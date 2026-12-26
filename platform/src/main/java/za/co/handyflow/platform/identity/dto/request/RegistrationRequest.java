package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POST /onboarding/registrations.
 *
 * @param acceptedDocuments ids of the versions of the terms and the privacy policy that the person saw
 * @param marketing         by channel (EMAIL, SMS, WHATSAPP); only what the person ticked. Never needed to sign up
 */
public record RegistrationRequest(
        @NotBlank(message = "Your name is required") @Size(max = 200, message = "Your name is too long") String fullName,
        @NotBlank(message = "Email is required") @Email(message = "Invalid email format") @Size(max = 255) String email,
        @NotBlank(message = "Password is required") @Size(min = 8, max = 72, message = "Use 8 to 72 characters for the password") String password,
        @NotBlank(message = "Business name is required") @Size(min = 2, max = 255, message = "Business name must be 2-255 characters") String businessName,
        @Size(max = 50, message = "Phone number is too long") String phone,
        @NotBlank(message = "Choose the kind of business") String businessType,
        @NotBlank(message = "Say how many people work here") String sizeBand,
        List<String> moduleKeys,
        @NotNull(message = "Please accept the terms and the privacy policy") List<UUID> acceptedDocuments,
        Map<String, Boolean> marketing,
        @Size(max = 50) String promoCode) {}
