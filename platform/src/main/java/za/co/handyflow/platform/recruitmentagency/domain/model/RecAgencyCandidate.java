package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * The agency's own candidate pool — a person the agency knows about,
 * independent of any specific requisition. One candidate can be
 * submitted against multiple requisitions over time (see
 * RecAgencyPlacement, which links a candidate to a specific
 * requisition attempt).
 * <p>
 * CV STORAGE: cvStorageKey is an opaque reference into
 * shared.FileStorageService — deliberately NOT base64-encoded directly
 * into this table. The original platform gap analysis flagged exactly
 * that antipattern in recruiter's own CV storage; built correctly here
 * from the start rather than repeating it in a second module.
 */
@Entity
@Table(name = "reca_candidates")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyCandidate {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId; // the AGENCY's tenant

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "email")
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "current_title")
    private String currentTitle;

    @Column(name = "current_employer")
    private String currentEmployer;

    /** Search keys worked out from {@link #skills} on every save (see RecAgencySkills.indexKey); never edited by hand. */
    @Column(name = "skills_key", columnDefinition = "TEXT")
    private String skillsKey;

    @Column(name = "skills", columnDefinition = "TEXT")
    private String skills; // free-text, comma-separated — a real
    // structured skills taxonomy is future work,
    // not built in this foundation pass

    @Column(name = "source")
    private String source; // REFERRAL | LINKEDIN | JOB_BOARD | DATABASE | OTHER

    @Column(name = "cv_file_name")
    private String cvFileName;

    @Column(name = "cv_storage_key")
    private String cvStorageKey; // opaque FileStorageService reference — see class Javadoc

    // NEW: Gate 0 — Recruitment Agency as EvidenceFacade's second real
    // consumer. Deliberately a SEPARATE column from cvStorageKey, not a
    // replacement — EvidenceFacade.attach() intentionally doesn't
    // expose its internal storageKey (correct encapsulation), so this
    // stores the evidenceId instead and resolves through the facade,
    // never touching FileStorageService directly for new uploads.
    // Existing candidates (cv_storage_key already populated) keep
    // working via the legacy path in downloadCv() below — this column
    // stays null for them.
    @Column(name = "cv_evidence_id")
    private UUID cvEvidenceId;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "city")
    private String city;

    @Column(name = "province")
    private String province;

    @Column(name = "willing_to_relocate", nullable = false)
    private boolean willingToRelocate;

    @Column(name = "notice_period")
    private String noticePeriod; // IMMEDIATE | ONE_WEEK | TWO_WEEKS | ONE_MONTH | TWO_MONTHS | THREE_MONTHS_PLUS

    @Column(name = "expected_salary", precision = 15, scale = 2)
    private java.math.BigDecimal expectedSalary; // per month, rand

    @Column(name = "work_authorisation")
    private String workAuthorisation; // SA_CITIZEN | PERMANENT_RESIDENT | WORK_PERMIT | NEEDS_PERMIT

    @Column(name = "work_permit_expires_on")
    private java.time.LocalDate workPermitExpiresOn;

    @Column(name = "highest_qualification")
    private String highestQualification;

    @Column(name = "years_experience")
    private Integer yearsExperience;

    @Column(name = "linkedin_url")
    private String linkedinUrl;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE"; // ACTIVE | PLACED | DO_NOT_CONTACT

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Optimistic lock: two people saving the same record at once no longer overwrite each other (hardening patch). */
    @Version
    private Long version;

    @PrePersist
    @PreUpdate
    void refreshSkillsKey() {
        this.skillsKey = skills == null ? null : RecAgencySkills.indexKey(skills);
    }

    /** Works out the search keys now. Used by the start-up backfill for candidates saved before the keys existed. */
    public void reindexSkills() {
        refreshSkillsKey();
    }

    public static RecAgencyCandidate create(UUID tenantId, String fullName, String email, String phone,
                                            String currentTitle, String currentEmployer,
                                            String skills, String source) {
        RecAgencyCandidate c = new RecAgencyCandidate();
        c.tenantId = tenantId;
        c.fullName = fullName;
        c.email = email;
        c.phone = phone;
        c.currentTitle = currentTitle;
        c.currentEmployer = currentEmployer;
        c.skills = RecAgencySkills.normalise(skills);
        c.source = source;
        c.status = "ACTIVE";
        c.createdAt = Instant.now();
        c.updatedAt = Instant.now();
        return c;
    }

    public void attachCv(String fileName, String storageKey) {
        this.cvFileName = fileName;
        this.cvStorageKey = storageKey;
        this.updatedAt = Instant.now();
    }

    // NEW: the Evidence-backed path — see field Javadoc above.
    public void attachCvEvidence(UUID evidenceId, String fileName) {
        this.cvEvidenceId = evidenceId;
        this.cvFileName = fileName;
        this.updatedAt = Instant.now();
    }

    public void update(String fullName, String email, String phone, String currentTitle,
                       String currentEmployer, String skills, String notes) {
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.currentTitle = currentTitle;
        this.currentEmployer = currentEmployer;
        this.skills = skills;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    /** The whole profile in one go: the form on the candidate page saves everything it shows. Blank text is stored as nothing. */
    public void updateProfile(String fullName, String email, String phone, String currentTitle, String currentEmployer,
                              String skills, String notes, String summary, String city, String province,
                              boolean willingToRelocate, String noticePeriod, java.math.BigDecimal expectedSalary,
                              String workAuthorisation, java.time.LocalDate workPermitExpiresOn,
                              String highestQualification, Integer yearsExperience, String linkedinUrl) {
        this.fullName = fullName.trim();
        this.email = blank(email);
        this.phone = blank(phone);
        this.currentTitle = blank(currentTitle);
        this.currentEmployer = blank(currentEmployer);
        this.skills = RecAgencySkills.normalise(skills);
        this.notes = blank(notes);
        this.summary = blank(summary);
        this.city = blank(city);
        this.province = blank(province);
        this.willingToRelocate = willingToRelocate;
        this.noticePeriod = blank(noticePeriod);
        this.expectedSalary = expectedSalary;
        this.workAuthorisation = blank(workAuthorisation);
        this.workPermitExpiresOn = "WORK_PERMIT".equals(this.workAuthorisation) ? workPermitExpiresOn : null;
        this.highestQualification = blank(highestQualification);
        this.yearsExperience = yearsExperience;
        this.linkedinUrl = blank(linkedinUrl);
        this.updatedAt = Instant.now();
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    /**
     * Removes everything that identifies the person, keeping the record itself so placements and invoices that refer to it stay whole.
     * The name becomes "Erased candidate"; contact details, skills, notes and the CV link are cleared.
     */
    public void erase() {
        this.fullName = "Erased candidate";
        this.email = null;
        this.phone = null;
        this.currentTitle = null;
        this.currentEmployer = null;
        this.skills = null;
        this.notes = null;
        this.summary = null;
        this.city = null;
        this.province = null;
        this.expectedSalary = null;
        this.workPermitExpiresOn = null;
        this.highestQualification = null;
        this.linkedinUrl = null;
        this.cvFileName = null;
        this.cvStorageKey = null;
        this.cvEvidenceId = null;
        this.status = "ERASED";
        this.updatedAt = Instant.now();
    }

    public void markPlaced() {
        this.status = "PLACED";
        this.updatedAt = Instant.now();
    }

    public void markDoNotContact() {
        this.status = "DO_NOT_CONTACT";
        this.updatedAt = Instant.now();
    }
}