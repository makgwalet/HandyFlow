package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientScorecardMath.Scorecard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ClientProfileDtos {

    private ClientProfileDtos() {}

    public record ClientDetails(String physicalAddress, String city, String province, String postalCode,
                                String website, String businessFocus, String companySize,
                                String preferredContactMethod, String accountOwnerName) {}

    public record UpdateClientDetailsRequest(String physicalAddress, String city, String province, String postalCode,
                                             String website, String businessFocus, String companySize,
                                             String preferredContactMethod, String accountOwnerName, String notes) {}

    public record ContactResponse(UUID id, String fullName, String jobTitle, String email, String phone,
                                  String role, boolean primary, boolean receivesInvoices) {}

    public record ContactRequest(@NotBlank String fullName, String jobTitle, String email, String phone,
                                 @Pattern(regexp = "HIRING_MANAGER|HR|FINANCE|DECISION_MAKER|OTHER") String role,
                                 boolean primary, boolean receivesInvoices) {}

    public record InteractionResponse(UUID id, UUID contactId, String contactName, String kind, String summary,
                                      Instant occurredAt, LocalDate followUpOn, String createdByName) {}

    public record InteractionRequest(UUID contactId,
                                     @NotBlank @Pattern(regexp = "CALL|EMAIL|MEETING|NOTE|OTHER") String kind,
                                     @NotBlank String summary, Instant occurredAt, LocalDate followUpOn) {}

    /** Everything the client page needs in one call. */
    public record ClientProfileResponse(AgencyClientResponse client, ClientDetails details,
                                        List<ContactResponse> contacts, Scorecard scorecard,
                                        List<InteractionResponse> recentActivity) {}
}
