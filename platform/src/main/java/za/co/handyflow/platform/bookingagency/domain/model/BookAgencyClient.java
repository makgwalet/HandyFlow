package za.co.handyflow.platform.bookingagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A client business the agency manages bookings/scheduling for. Mirrors
 * PayClient/RecAgencyClient's role: the agency's OWN record of a
 * client, not necessarily linked to a HandyFlow tenant at all.
 * <p>
 * DELIBERATELY NO BILLING-RATE FIELD HERE YET — unlike RecAgencyClient's
 * placementFeePct or a Payroll-Bureau-style perEmployeeFee, this
 * module's billing model (flat retainer vs. per-booking fee) hasn't
 * been decided (see this module's own package-info.java). Adding a
 * field now would mean guessing at a shape that might be wrong —
 * better to add it deliberately once the billing layer is actually
 * being built and the real model is known.
 */
@Entity
@Table(name = "booka_agency_clients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyClient {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId; // the AGENCY's tenant

    @Column(name = "trading_name", nullable = false)
    private String tradingName;

    @Column(name = "business_type")
    private String businessType; // free-text description of the client's own business (e.g. "hair salon", "plumber", "medical practice") — informs how the agency's staff should answer calls/book on their behalf

    @Column(name = "timezone")
    private String timezone = "Africa/Johannesburg"; // stored per-client deliberately, not assumed platform-wide — an agency could plausibly serve a client outside SA

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone")
    private String contactPhone;

    @Column(name = "onboarded_at")
    private LocalDate onboardedAt;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE"; // ACTIVE | INACTIVE

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "monthly_retainer_amount", precision = 15, scale = 2)
    private java.math.BigDecimal monthlyRetainerAmount;
    // Nullable deliberately — a client onboarded before a rate is
    // negotiated shouldn't block onboarding itself; billing generation
    // will reject with a clear error if this is null when someone tries
    // to invoice, rather than silently charging zero.

    @Column(name = "included_bookings")
    private Integer includedBookings;
    // Bookings the retainer already covers each month. Only used when there is a fee per extra booking.

    @Column(name = "extra_booking_fee", precision = 15, scale = 2)
    private java.math.BigDecimal extraBookingFee;
    // Fee for each booking above includedBookings. Null or zero = no per-booking charge.

    @Column(name = "included_interactions")
    private Integer includedInteractions;
    // Contacts handled (from the interaction log) that the retainer already covers each month.

    @Column(name = "interaction_fee", precision = 15, scale = 2)
    private java.math.BigDecimal interactionFee;
    // Fee for each contact above includedInteractions. Null or zero = no per-contact charge. Spam is never charged.

    @Column(name = "minute_fee", precision = 15, scale = 2)
    private java.math.BigDecimal minuteFee;
    // Fee for each minute handled, added on top. Null or zero = no per-minute charge.

    @Column(name = "answering_number", length = 50)
    private String answeringNumber;
    // The line customers dial; the agency answers it for this client.

    @Column(name = "customer_reminders", nullable = false)
    private boolean customerReminders = true;
    // False: this client's customers are not sent booking reminders (confirmations still go).

    @Column(name = "customer_self_service", nullable = false)
    private boolean customerSelfService = true;
    // False: no move/cancel link in this client's customer emails, and a link already sent stops working.

    @Column(name = "requires_approval", nullable = false)
    private boolean requiresApproval = false;
    // True: bookings made for this client wait (PENDING) until the client approves them in the portal.

    @Version
    private Long version;

    public static BookAgencyClient create(UUID tenantId, String tradingName, String businessType,
                                          String timezone, String contactName, String contactEmail,
                                          String contactPhone) {
        BookAgencyClient c = new BookAgencyClient();
        c.tenantId = tenantId;
        c.tradingName = tradingName.trim();
        c.businessType = businessType;
        c.timezone = timezone != null ? timezone : "Africa/Johannesburg";
        c.contactName = contactName;
        c.contactEmail = contactEmail;
        c.contactPhone = contactPhone;
        c.onboardedAt = LocalDate.now();
        c.status = "ACTIVE";
        c.createdAt = Instant.now();
        c.updatedAt = Instant.now();
        return c;
    }

    public void update(String tradingName, String businessType, String timezone,
                       String contactName, String contactEmail, String contactPhone, String notes) {
        this.tradingName = tradingName.trim();
        // A field that is not sent (null) keeps its value, so an edit form that leaves out time zone, phone or notes cannot blank them.
        // To clear an optional field, send it empty.
        if (timezone != null && !timezone.isBlank()) this.timezone = timezone;
        if (businessType != null) this.businessType = emptyToNull(businessType);
        if (contactName != null) this.contactName = emptyToNull(contactName);
        if (contactEmail != null) this.contactEmail = emptyToNull(contactEmail);
        if (contactPhone != null) this.contactPhone = emptyToNull(contactPhone);
        if (notes != null) this.notes = emptyToNull(notes);
        this.updatedAt = Instant.now();
    }

    private static String emptyToNull(String s) { return s.isBlank() ? null : s.trim(); }

    public void deactivate() {
        this.status = "INACTIVE";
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

    public void setMonthlyRetainerAmount(java.math.BigDecimal v) {
        this.monthlyRetainerAmount = v;
        this.updatedAt = Instant.now();
    }

    /** Null leaves a value as it is; zero for the fee switches the per-booking charge off. */
    public void setBillingTerms(Integer includedBookings, java.math.BigDecimal extraBookingFee) {
        if (includedBookings != null) this.includedBookings = includedBookings;
        if (extraBookingFee != null) this.extraBookingFee = extraBookingFee;
        this.updatedAt = Instant.now();
    }

    /** Null leaves it as it is; blank clears it. */
    public void setAnsweringNumber(String number) {
        if (number == null) return;
        this.answeringNumber = number.isBlank() ? null : number.trim();
        this.updatedAt = Instant.now();
    }

    /** Null leaves a value as it is; zero for a fee switches that charge off. */
    public void setInteractionTerms(Integer includedInteractions, java.math.BigDecimal interactionFee, java.math.BigDecimal minuteFee) {
        if (includedInteractions != null) this.includedInteractions = includedInteractions;
        if (interactionFee != null) this.interactionFee = interactionFee;
        if (minuteFee != null) this.minuteFee = minuteFee;
        this.updatedAt = Instant.now();
    }

    /** Blank contact-billing fields on an edit mean "none". */
    public void clearInteractionTermsNotGiven(Integer includedInteractions, java.math.BigDecimal interactionFee, java.math.BigDecimal minuteFee) {
        if (includedInteractions == null) this.includedInteractions = null;
        if (interactionFee == null) this.interactionFee = null;
        if (minuteFee == null) this.minuteFee = null;
        this.updatedAt = Instant.now();
    }

    /** Blank billing fields on an edit mean "none": removes whichever of the retainer, included bookings and extra fee were not given. */
    public void clearBillingTermsNotGiven(java.math.BigDecimal retainer, Integer includedBookings, java.math.BigDecimal extraBookingFee) {
        if (retainer == null) this.monthlyRetainerAmount = null;
        if (includedBookings == null) this.includedBookings = null;
        if (extraBookingFee == null) this.extraBookingFee = null;
        this.updatedAt = Instant.now();
    }

    /** Null leaves the setting as it is. */
    public void setCustomerReminders(Boolean on) {
        if (on != null) this.customerReminders = on;
    }

    /** Null leaves the setting as it is. */
    public void setCustomerSelfService(Boolean on) {
        if (on != null) this.customerSelfService = on;
    }

    /** Null leaves the setting as it is. */
    public void setRequiresApproval(Boolean on) {
        if (on != null) this.requiresApproval = on;
    }
}
