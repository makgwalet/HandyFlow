package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateProfileRules.Completeness;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CandidateProfileDtos {

    private CandidateProfileDtos() {}

    public record UpdateCandidateProfileRequest(
            @NotBlank String fullName, String email, String phone, String currentTitle, String currentEmployer,
            String skills, String notes, String summary, String city, String province, boolean willingToRelocate,
            String noticePeriod, @Min(0) BigDecimal expectedSalary, String workAuthorisation, LocalDate workPermitExpiresOn,
            String highestQualification, Integer yearsExperience, String linkedinUrl) {}

    public record ApplicationLine(UUID id, UUID requisitionId, String roleTitle, String clientName, String stage,
                                  Instant appliedAt, String rejectionReason) {}

    public record PlacementLine(UUID id, UUID requisitionId, String roleTitle, String clientName, String stage,
                                Instant submittedAt, Instant placedAt) {}

    public record ConsentLine(String purpose, LocalDate grantedOn, LocalDate expiresOn, String status) {} // ACTIVE | EXPIRED | WITHDRAWN

    public record ActivityLine(Instant at, String text) {}

    public record CandidateProfileResponse(
            CandidateResponse candidate, String summary, String linkedinUrl, boolean willingToRelocate,
            LocalDate workPermitExpiresOn, Completeness completeness, List<String> warnings,
            List<ApplicationLine> applications, List<PlacementLine> placements, List<ConsentLine> consents,
            List<ActivityLine> activity) {}
}
