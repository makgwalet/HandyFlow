package za.co.handyflow.platform.accountant.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity(name = "AccountantClient")
@Table(name = "acc_clients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccClient {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "entity_type",  nullable = false) private String entityType;
    @Column(name = "trading_name", nullable = false) private String tradingName;
    @Column(name = "registered_name")                private String registeredName;
    @Column(name = "registration_number")            private String registrationNumber;
    @Column(name = "tax_reference_number")           private String taxReferenceNumber;
    @Column(name = "vat_number")                     private String vatNumber;
    @Column(name = "income_tax_number")              private String incomeTaxNumber;
    @Column(name = "vat_category")                   private String vatCategory;
    @Column(name = "year_end_month", nullable = false) private int yearEndMonth;
    @Column(name = "risk_rating",    nullable = false) private String riskRating = "LOW";
    @Column(name = "fica_completed") private boolean ficaCompleted;
    @Column(name = "fica_completed_date") private LocalDate ficaCompletedDate;
    @Column(name = "sars_agent_appointed") private boolean sarsAgentAppointed;
    @Column(name = "sars_agent_date") private LocalDate sarsAgentDate;
    @Column(name = "tcs_pin")                        private String tcsPin;
    @Column(name = "tcs_pin_expiry")                 private LocalDate tcsPinExpiry;
    // NEW: closes the audit's "TCS PIN expiry reminders" gap. Same
    // belt-and-braces pattern as AccountantTaxDeadline's own
    // reminder30Sent/reminder7Sent/reminder1Sent — see the migration's
    // own comment for why both a flag AND an exact-date match are used
    // together, not just one or the other.
    @Column(name = "tcs_pin_reminder_30_sent", nullable = false) private boolean tcsPinReminder30Sent = false;
    @Column(name = "tcs_pin_reminder_7_sent",  nullable = false) private boolean tcsPinReminder7Sent  = false;
    @Column(name = "tcs_pin_reminder_1_sent",  nullable = false) private boolean tcsPinReminder1Sent  = false;
    @Column(name = "cipc_anniversary_date")          private LocalDate cipcAnniversaryDate;
    @Column(name = "cipc_last_return_date")          private LocalDate cipcLastReturnDate;
    @Column(name = "onboarding_status", nullable = false) private String onboardingStatus = "NEW";
    // NEW: closes the audit's "client-facing deadline reminder emails"
    // gap. Defaults to true — see the migration's own comment for why.
    @Column(name = "paye_registered", nullable = false)       private boolean payeRegistered = false;
    @Column(name = "provisional_taxpayer", nullable = false)  private boolean provisionalTaxpayer = false;
    @Column(name = "client_deadline_reminders_enabled", nullable = false) private boolean clientDeadlineRemindersEnabled = true;
    @Column(name = "crm_customer_id")                private UUID crmCustomerId;
    @Column(name = "linked_tenant_id")               private UUID linkedTenantId;
    @Column(name = "contact_email")                  private String contactEmail;
    @Column(name = "contact_phone")                  private String contactPhone;
    @Column(name = "address_street")                 private String addressStreet;
    @Column(name = "address_suburb")                 private String addressSuburb;
    @Column(name = "address_city")                   private String addressCity;
    @Column(name = "address_province")               private String addressProvince;
    @Column(name = "address_postal_code")            private String addressPostalCode;
    @Column(name = "active")                         private boolean active = true;
    @Column(name = "deleted_at")                     private Instant deletedAt;
    @Column(name = "created_at", updatable = false)  private Instant createdAt;
    @Column(name = "updated_at")                     private Instant updatedAt;
    @Version                                         private Long version;

    public static AccClient create(TenantId tenantId, String entityType, String tradingName,
                                   String registeredName, String registrationNumber,
                                   String taxReferenceNumber, String vatNumber,
                                   String vatCategory, int yearEndMonth,
                                   String contactEmail, String contactPhone) {
        AccClient c = new AccClient();
        c.tenantId            = tenantId;
        c.entityType          = entityType.toUpperCase();
        c.tradingName         = tradingName.trim();
        c.registeredName      = registeredName;
        c.registrationNumber  = registrationNumber;
        c.taxReferenceNumber  = taxReferenceNumber;
        c.vatNumber           = vatNumber;
        c.vatCategory         = vatCategory;
        c.yearEndMonth        = yearEndMonth;
        c.contactEmail        = contactEmail;
        c.contactPhone        = contactPhone;
        c.provisionalTaxpayer = java.util.Set.of("PTY_LTD", "CC", "TRUST").contains(c.entityType);
        c.createdAt           = Instant.now();
        c.updatedAt           = Instant.now();
        return c;
    }

    /** Applies only the fields that are not null; a blank string clears an optional field. */
    public void updateDetails(String tradingName, String registeredName, String registrationNumber,
                              String taxReferenceNumber, String vatNumber, String vatCategory,
                              Integer yearEndMonth, String contactEmail, String contactPhone) {
        if (tradingName != null) this.tradingName = tradingName.trim();
        if (registeredName != null) this.registeredName = blankToNull(registeredName);
        if (registrationNumber != null) this.registrationNumber = blankToNull(registrationNumber);
        if (taxReferenceNumber != null) this.taxReferenceNumber = blankToNull(taxReferenceNumber);
        if (vatNumber != null) this.vatNumber = blankToNull(vatNumber);
        if (vatCategory != null) this.vatCategory = vatCategory.isBlank() ? null : vatCategory.trim().toUpperCase();
        if (yearEndMonth != null) this.yearEndMonth = yearEndMonth;
        if (contactEmail != null) this.contactEmail = blankToNull(contactEmail);
        if (contactPhone != null) this.contactPhone = blankToNull(contactPhone);
        this.updatedAt = Instant.now();
    }

    public void updateRegistrations(Boolean payeRegistered, Boolean provisionalTaxpayer) {
        if (payeRegistered != null) this.payeRegistered = payeRegistered;
        if (provisionalTaxpayer != null) this.provisionalTaxpayer = provisionalTaxpayer;
        this.updatedAt = Instant.now();
    }

    private static String blankToNull(String s) { return s.isBlank() ? null : s.trim(); }

    public void updateRisk(String riskRating) {
        this.riskRating = riskRating;
        this.updatedAt  = Instant.now();
    }

    public void updateAddress(String street, String suburb, String city, String province, String postalCode) {
        this.addressStreet     = street;
        this.addressSuburb     = suburb;
        this.addressCity       = city;
        this.addressProvince   = province;
        this.addressPostalCode = postalCode;
        this.updatedAt         = Instant.now();
    }

    public void markFicaComplete() {
        this.ficaCompleted     = true;
        this.ficaCompletedDate = LocalDate.now();
        this.updatedAt         = Instant.now();
    }

    public void markSarsAgentAppointed() {
        this.sarsAgentAppointed = true;
        this.sarsAgentDate      = LocalDate.now();
        this.updatedAt          = Instant.now();
    }

    public void updateTcsPin(String pin, LocalDate expiry) {
        this.tcsPin      = pin;
        this.tcsPinExpiry = expiry;
        // NEW: reset reminder flags whenever the PIN/expiry changes —
        // otherwise a new, later expiry date could silently never
        // trigger reminders if the flags were already true from
        // tracking a previous, now-irrelevant expiry cycle.
        this.tcsPinReminder30Sent = false;
        this.tcsPinReminder7Sent  = false;
        this.tcsPinReminder1Sent  = false;
        this.updatedAt   = Instant.now();
    }

    public void markTcsPinReminder30Sent() { this.tcsPinReminder30Sent = true; this.updatedAt = Instant.now(); }
    public void markTcsPinReminder7Sent()  { this.tcsPinReminder7Sent  = true; this.updatedAt = Instant.now(); }
    public void markTcsPinReminder1Sent()  { this.tcsPinReminder1Sent  = true; this.updatedAt = Instant.now(); }

    public void setOnboardingStatus(String status) {
        this.onboardingStatus = status;
        this.updatedAt        = Instant.now();
    }

    public void setClientDeadlineRemindersEnabled(boolean enabled) {
        this.clientDeadlineRemindersEnabled = enabled;
        this.updatedAt = Instant.now();
    }

    public void softDelete() {
        this.deletedAt = Instant.now();
        this.active    = false;
        this.updatedAt = Instant.now();
    }

    public boolean isDeleted() { return deletedAt != null; }

    @PreUpdate void onUpdate() { this.updatedAt = Instant.now(); }
}