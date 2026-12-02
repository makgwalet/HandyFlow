package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAdvertRules.AdvertCheck;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisitionBrief;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class RequisitionBriefDtos {

    private RequisitionBriefDtos() {}

    /**
     * One form, whole role. clientId is needed to create and ignored on update. wordingConfirmed is the person saying they have read the
     * flagged advert wording and accept it; without it, a role whose wording is flagged as unlawful is not saved.
     */
    public record BriefRequest(
            UUID clientId, @NotBlank String title, String description, BigDecimal salaryMin, BigDecimal salaryMax, String location,
            String employmentType, LocalDate targetStartDate, String notes,
            String requirements, String mustHaveSkills, String niceToHaveSkills, Integer minExperienceYears, String minQualification,
            String salaryPeriod, String benefits, String workArrangement, String province, Integer contractMonths, Integer headcount,
            UUID hiringContactId, LocalDate closingDate, Integer probationMonths, String reportsTo, String workHours,
            boolean designatedGroupPreference, String eeStatement, String inherentRequirements, String vettingChecks,
            Boolean foreignNationalsConsidered, boolean wordingConfirmed) {}

    public record BriefResponse(RequisitionResponse requisition, RecAgencyRequisitionBrief brief, AdvertCheck check,
                                String wordingConfirmedBy, Instant wordingConfirmedAt, String advertPreview) {}

    public record CheckResponse(AdvertCheck check, String advertPreview) {}
}
