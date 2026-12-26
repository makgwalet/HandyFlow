package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * @param password          a new one, or with {@code existingAccount} the one the person already uses for another company
 * @param acceptedDocuments ids of the versions of the terms and the privacy policy that were shown
 */
public record AcceptInvitationRequest(
        @NotBlank String token,
        @NotBlank @Size(min = 8, max = 72) String password,
        Boolean existingAccount,
        List<UUID> acceptedDocuments
) {
    public AcceptInvitationRequest(String token, String password) { this(token, password, null, null); }
}
