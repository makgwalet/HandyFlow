package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A client's open role the agency is trying to fill. Mirrors the shape
 * of recruiter's own Job entity (title/description/salary range) but
 * scoped to an agency client rather than the agency's own tenant —
 * the agency isn't hiring for itself here, it's filling a role on
 * someone else's behalf.
 */
@Entity
@Table(name = "reca_requisitions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyRequisition {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId; // the AGENCY's tenant

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "requisition_number", nullable = false)
    private String requisitionNumber;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "salary_min", precision = 15, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 15, scale = 2)
    private BigDecimal salaryMax;

    @Column(name = "location")
    private String location;

    @Column(name = "employment_type")
    private String employmentType; // PERMANENT | CONTRACT | TEMP

    @Column(name = "status", nullable = false)
    private String status = "OPEN"; // OPEN | FILLED | CANCELLED | ON_HOLD

    @Column(name = "target_start_date")
    private java.time.LocalDate targetStartDate;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "filled_at")
    private Instant filledAt;

    @Column(name = "show_to_candidates", nullable = false)
    private boolean showToCandidates = false;

    /** Set when this role replaces a placement that failed its guarantee; a candidate placed on it carries no fee. */
    @Column(name = "replacement_for_placement_id")
    private UUID replacementForPlacementId;

    /** What invited candidates read about the role in their portal. Never the agency's own description or notes. */
    @Column(name = "candidate_summary", columnDefinition = "TEXT")
    private String candidateSummary;

    public void setCandidateVisibility(boolean visible, String summary) {
        this.showToCandidates = visible;
        this.candidateSummary = summary == null || summary.isBlank() ? null : summary.trim();
        this.updatedAt = Instant.now();
    }

    @Column(name = "requirements", columnDefinition = "TEXT")
    private String requirements;

    @Column(name = "must_have_skills", columnDefinition = "TEXT")
    private String mustHaveSkills;

    @Column(name = "nice_to_have_skills", columnDefinition = "TEXT")
    private String niceToHaveSkills;

    @Column(name = "min_experience_years")
    private Integer minExperienceYears;

    @Column(name = "min_qualification")
    private String minQualification;

    @Column(name = "salary_period", nullable = false)
    private String salaryPeriod = "MONTH"; // MONTH | YEAR | HOUR

    @Column(name = "benefits", columnDefinition = "TEXT")
    private String benefits;

    @Column(name = "work_arrangement")
    private String workArrangement; // ONSITE | HYBRID | REMOTE

    @Column(name = "province")
    private String province;

    @Column(name = "contract_months")
    private Integer contractMonths;

    @Column(name = "headcount", nullable = false)
    private int headcount = 1;

    @Column(name = "hiring_contact_id")
    private UUID hiringContactId;

    @Column(name = "closing_date")
    private LocalDate closingDate;

    @Column(name = "probation_months")
    private Integer probationMonths;

    @Column(name = "reports_to")
    private String reportsTo;

    @Column(name = "work_hours")
    private String workHours;

    @Column(name = "designated_group_preference", nullable = false)
    private boolean designatedGroupPreference;

    @Column(name = "ee_statement", columnDefinition = "TEXT")
    private String eeStatement;

    @Column(name = "inherent_requirements", columnDefinition = "TEXT")
    private String inherentRequirements;

    @Column(name = "vetting_checks", columnDefinition = "TEXT")
    private String vettingChecks;

    @Column(name = "foreign_nationals_considered", nullable = false)
    private boolean foreignNationalsConsidered = true;

    @Column(name = "wording_confirmed_by")
    private String wordingConfirmedBy;

    @Column(name = "wording_confirmed_at")
    private Instant wordingConfirmedAt;

    /** Optimistic lock: two people saving the same record at once no longer overwrite each other (hardening patch). */
    @Version
    private Long version;

    /** Saves the full brief. Blank text is stored as nothing. */
    public void applyBrief(RecAgencyRequisitionBrief b) {
        this.requirements = blank(b.requirements());
        this.mustHaveSkills = blank(b.mustHaveSkills());
        this.niceToHaveSkills = blank(b.niceToHaveSkills());
        this.minExperienceYears = b.minExperienceYears();
        this.minQualification = blank(b.minQualification());
        this.salaryPeriod = b.salaryPeriod() == null || b.salaryPeriod().isBlank() ? "MONTH" : b.salaryPeriod();
        this.benefits = blank(b.benefits());
        this.workArrangement = blank(b.workArrangement());
        this.province = blank(b.province());
        this.contractMonths = b.contractMonths();
        this.headcount = b.headcount();
        this.hiringContactId = b.hiringContactId();
        this.closingDate = b.closingDate();
        this.probationMonths = b.probationMonths();
        this.reportsTo = blank(b.reportsTo());
        this.workHours = blank(b.workHours());
        this.designatedGroupPreference = b.designatedGroupPreference();
        this.eeStatement = blank(b.eeStatement());
        this.inherentRequirements = blank(b.inherentRequirements());
        this.vettingChecks = blank(b.vettingChecks());
        this.foreignNationalsConsidered = b.foreignNationalsConsidered();
        this.updatedAt = Instant.now();
    }

    /** Records who accepted advert wording the checker flagged, so it can be answered for later. Cleared when the wording is clean. */
    public void recordWordingConfirmation(String by) {
        this.wordingConfirmedBy = by;
        this.wordingConfirmedAt = Instant.now();
    }

    public void clearWordingConfirmation() {
        this.wordingConfirmedBy = null;
        this.wordingConfirmedAt = null;
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    public static RecAgencyRequisition create(UUID tenantId, UUID clientId, String requisitionNumber,
                                              String title, String description,
                                              BigDecimal salaryMin, BigDecimal salaryMax,
                                              String location, String employmentType,
                                              java.time.LocalDate targetStartDate) {
        RecAgencyRequisition r = new RecAgencyRequisition();
        r.tenantId = tenantId;
        r.clientId = clientId;
        r.requisitionNumber = requisitionNumber;
        r.title = title;
        r.description = description;
        r.salaryMin = salaryMin;
        r.salaryMax = salaryMax;
        r.location = location;
        r.employmentType = employmentType != null ? employmentType : "PERMANENT";
        r.targetStartDate = targetStartDate;
        r.status = "OPEN";
        r.createdAt = Instant.now();
        r.updatedAt = Instant.now();
        return r;
    }

    public void markAsReplacementFor(UUID placementId) {
        this.replacementForPlacementId = placementId;
    }

    public void markFilled() {
        if (!"OPEN".equals(status) && !"ON_HOLD".equals(status)) {
            throw new IllegalStateException("Only an OPEN or ON_HOLD requisition can be marked filled");
        }
        this.status = "FILLED";
        this.filledAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void cancel() {
        this.status = "CANCELLED";
        this.updatedAt = Instant.now();
    }

    public void putOnHold() {
        this.status = "ON_HOLD";
        this.updatedAt = Instant.now();
    }


    public void update(String title, String description, BigDecimal salaryMin, BigDecimal salaryMax,
                       String location, String employmentType, LocalDate targetStartDate, String notes) {
        if ("CANCELLED".equals(this.status)) {
            throw new IllegalStateException("Cannot edit a cancelled requisition");
        }
        this.title = title;
        this.description = description;
        this.salaryMin = salaryMin;
        this.salaryMax = salaryMax;
        this.location = location;
        this.employmentType = employmentType;
        this.targetStartDate = targetStartDate;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    // Real, motivated case: a PLACED candidate later fails their guarantee
// period (RecAgencyPlacement's own scope note admits this workflow was
// never built) — the requisition needs to come back to OPEN to search
// for a replacement. Also covers undoing an accidental CANCELLED/ON_HOLD.
    public void reopen() {
        if ("OPEN".equals(this.status)) {
            throw new IllegalStateException("This requisition is already open");
        }
        this.status = "OPEN";
        this.filledAt = null;
        this.updatedAt = Instant.now();
    }
}