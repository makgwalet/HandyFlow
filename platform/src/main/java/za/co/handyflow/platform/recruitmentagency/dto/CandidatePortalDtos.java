package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Shapes used by the candidate portal and by the agency's invite screen. */
public final class CandidatePortalDtos {

    private CandidatePortalDtos() {}

    public record CandidateRegisterRequest(@NotBlank String inviteToken, @NotBlank @Size(min = 8, max = 100) String password, @NotBlank String fullName) {}
    public record AcceptInviteRequest(@NotBlank String inviteToken) {}
    public record AgencyLink(UUID grantId, String agencyName) {}
    public record MyProfile(UUID grantId, String agencyName, String fullName, String email, String phone,
                            String currentTitle, String currentEmployer, String skills, boolean hasCv,
                            String summary, String city, String province, boolean willingToRelocate, String noticePeriod,
                            BigDecimal expectedSalary, String workAuthorisation, LocalDate workPermitExpiresOn,
                            String highestQualification, Integer yearsExperience, String linkedinUrl) {}

    /**
     * Everything a candidate may change about themselves. It replaces what was there: a field left empty is cleared, so the portal
     * sends the whole form. Not here, on purpose: name and email (the email is the login), the agency's own notes, status and source.
     */
    public record UpdateMyProfileRequest(@Size(max = 50) String phone, @Size(max = 200) String currentTitle,
                                         @Size(max = 200) String currentEmployer, @Size(max = 2000) String skills,
                                         @Size(max = 2000) String summary, @Size(max = 100) String city, @Size(max = 50) String province,
                                         boolean willingToRelocate, @Size(max = 30) String noticePeriod, BigDecimal expectedSalary,
                                         @Size(max = 30) String workAuthorisation, LocalDate workPermitExpiresOn,
                                         @Size(max = 200) String highestQualification, Integer yearsExperience,
                                         @Size(max = 255) String linkedinUrl) {
        /** Just the four basic details, the rest cleared. */
        public UpdateMyProfileRequest(String phone, String currentTitle, String currentEmployer, String skills) {
            this(phone, currentTitle, currentEmployer, skills, null, null, null, false, null, null, null, null, null, null, null);
        }
    }
    public record GiveConsentRequest(@NotBlank String purpose) {}
    public record WithdrawMyConsentRequest(@NotNull @Size(max = 500) String reason) {}
    public record MyApplication(UUID id, String jobTitle, String status, Instant appliedAt, Instant updatedAt, boolean canWithdraw) {}
    public record OpenRole(UUID id, String title, String location, String employmentType, String summary, boolean applied) {}
    public record RoleVisibilityRequest(boolean visible, @Size(max = 4000) String summary) {}
    public record RoleVisibilityResponse(UUID requisitionId, boolean visible, String summary) {}
    public record WithdrawApplicationRequest(@Size(max = 500) String reason) {}
    public record MyDataExport(String agencyName, Instant exportedAt, MyProfile profile, List<ConsentResponse> consents, List<MyApplication> applications) {}
    public record CandidateAccessResponse(UUID id, String inviteEmail, String status, Instant invitedAt, Instant acceptedAt, Instant revokedAt) {}
}
