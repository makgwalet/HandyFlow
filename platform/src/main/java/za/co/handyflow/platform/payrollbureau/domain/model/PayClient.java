package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A client business the bureau runs payroll for. Mirrors AccClient's
 * role exactly: this is the bureau's OWN record of a client, not
 * necessarily linked to a HandyFlow tenant at all — a client business
 * that only exists as records inside this bureau's portfolio, same as
 * accountant's clients can.
 * <p>
 * Fields deliberately capture what payroll specifically needs that
 * AccClient doesn't: PAYE/UIF/SDL reference numbers (the client's own,
 * distinct from the bureau's), pay frequency, and pay day — the
 * information needed to actually run their payroll and generate their
 * SARS deadlines, mirroring how AccClient carries vatCategory/yearEndMonth
 * for accounting-specific deadline generation.
 */
@Entity
@Table(name = "pay_clients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayClient {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId; // the BUREAU's tenant, not the client's

    @Column(name = "trading_name", nullable = false)
    private String tradingName;

    @Column(name = "registration_number")
    private String registrationNumber;

    @Column(name = "paye_reference")
    private String payeReference;

    @Column(name = "uif_reference")
    private String uifReference;

    @Column(name = "sdl_reference")
    private String sdlReference; // null if exempt (payroll below SDL threshold)

    @Column(name = "pay_frequency", nullable = false)
    private String payFrequency = "MONTHLY"; // MONTHLY | WEEKLY | FORTNIGHTLY

    @Column(name = "pay_day")
    private Integer payDay; // day of month for MONTHLY; null for WEEKLY/FORTNIGHTLY

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone")
    private String contactPhone;

    @Column(name = "onboarded_at")
    private LocalDate onboardedAt;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE"; // ACTIVE | OFFBOARDED

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "address", columnDefinition = "TEXT")
    private String address;

    @Column(name = "logo_evidence_id")
    private UUID logoEvidenceId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "per_employee_fee", nullable = false, precision = 10, scale = 2)
    private java.math.BigDecimal perEmployeeFee = new java.math.BigDecimal("50.00");

    public void setPerEmployeeFee(java.math.BigDecimal v) {
        this.perEmployeeFee = v;
        this.updatedAt = Instant.now();
    }

    @Column(name = "minimum_fee_per_run", nullable = false, precision = 10, scale = 2)
    private java.math.BigDecimal minimumFeePerRun = java.math.BigDecimal.ZERO;

    public void setPricing(java.math.BigDecimal perEmployeeFee, java.math.BigDecimal minimumFeePerRun) {
        this.perEmployeeFee = perEmployeeFee; this.minimumFeePerRun = minimumFeePerRun; this.updatedAt = Instant.now();
    }

    @Column(name = "consultant_user_id") private UUID consultantUserId;
    @Column(name = "consultant_name") private String consultantName;
    @Column(name = "reviewer_user_id") private UUID reviewerUserId;
    @Column(name = "reviewer_name") private String reviewerName;
    @Column(name = "service_package") private String servicePackage;
    @Column(name = "sla_inputs_days") private Integer slaInputsDays;
    @Column(name = "sla_review_days") private Integer slaReviewDays;
    @Column(name = "sla_approval_days") private Integer slaApprovalDays;
    @Column(name = "activated_at") private Instant activatedAt;
    @Column(name = "activated_by") private UUID activatedBy;
    @Column(name = "onboarding_note") private String onboardingNote;

    @Column(name = "client_approval_required", nullable = false) private boolean clientApprovalRequired;

    @Column(name = "paye_method", nullable = false) private String payeMethod = "PERIODIC";

    public void setPayeMethod(String method) { this.payeMethod = method; this.updatedAt = Instant.now(); }

    public void setClientApprovalRequired(boolean v) { this.clientApprovalRequired = v; this.updatedAt = Instant.now(); }

    @Column(name = "eti_claimable", nullable = false) private boolean etiClaimable;
    @Column(name = "eti_claimable_note") private String etiClaimableNote;
    @Column(name = "eti_claimable_set_by") private java.util.UUID etiClaimableSetBy;
    @Column(name = "eti_claimable_set_at") private Instant etiClaimableSetAt;

    public void setEtiClaimable(boolean claimable, String note, java.util.UUID by) {
        this.etiClaimable = claimable; this.etiClaimableNote = note;
        this.etiClaimableSetBy = by; this.etiClaimableSetAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    @Version
    private Long version;

    public static PayClient create(UUID tenantId, String tradingName, String registrationNumber,
                                   String payeReference, String uifReference, String sdlReference,
                                   String payFrequency, Integer payDay,
                                   String contactName, String contactEmail, String contactPhone) {
        PayClient c = new PayClient();
        c.tenantId = tenantId;
        c.tradingName = tradingName.trim();
        c.registrationNumber = registrationNumber;
        c.payeReference = payeReference;
        c.uifReference = uifReference;
        c.sdlReference = sdlReference;
        c.payFrequency = payFrequency != null ? payFrequency : "MONTHLY";
        c.payDay = payDay;
        c.contactName = contactName;
        c.contactEmail = contactEmail;
        c.contactPhone = contactPhone;
        c.onboardedAt = LocalDate.now();
        c.status = "ACTIVE";
        c.createdAt = Instant.now();
        c.updatedAt = Instant.now();
        return c;
    }

    public void update(String tradingName, String contactName, String contactEmail,
                       String contactPhone, String payFrequency, Integer payDay, String notes) {
        this.tradingName = tradingName.trim();
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.payFrequency = payFrequency;
        this.payDay = payDay;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    public void setLogoEvidenceId(java.util.UUID logoEvidenceId) {
        this.logoEvidenceId = logoEvidenceId;
        this.updatedAt = java.time.Instant.now();
    }

    public java.util.UUID getLogoEvidenceId() {
        return this.logoEvidenceId;
    }

    public void setAddress(String address) { this.address = address; this.updatedAt = java.time.Instant.now(); }
    public String getAddress() { return this.address; }

    public void assign(UUID consultantId, String consultantName, UUID reviewerId, String reviewerName) {
        this.consultantUserId = consultantId; this.consultantName = consultantName;
        this.reviewerUserId = reviewerId; this.reviewerName = reviewerName;
        this.updatedAt = Instant.now();
    }

    public void setSla(String servicePackage, Integer inputsDays, Integer reviewDays, Integer approvalDays) {
        this.servicePackage = servicePackage;
        this.slaInputsDays = inputsDays; this.slaReviewDays = reviewDays; this.slaApprovalDays = approvalDays;
        this.updatedAt = Instant.now();
    }

    public void activate(UUID by, String note) {
        this.activatedAt = Instant.now(); this.activatedBy = by; this.onboardingNote = note;
        this.updatedAt = Instant.now();
    }

    public boolean isOnboarding() { return activatedAt == null && !"OFFBOARDED".equals(status); }

    public void offboard() {
        this.status = "OFFBOARDED";
        this.updatedAt = Instant.now();
    }

    public void reactivate() {
        this.status = "ACTIVE";
        this.updatedAt = Instant.now();
    }

    public void softDelete() {
        this.deletedAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}