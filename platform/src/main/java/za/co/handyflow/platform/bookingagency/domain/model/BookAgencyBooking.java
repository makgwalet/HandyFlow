package za.co.handyflow.platform.bookingagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * An actual appointment booked on a client's behalf. Mirrors
 * bookings.Booking's role, scoped to an agency client rather than the
 * agency's own tenant.
 */
@Entity
@Table(name = "booka_bookings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyBooking {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "offering_id", nullable = false)
    private UUID offeringId;

    @Column(name = "booking_number", nullable = false)
    private String bookingNumber;

    @Column(name = "customer_name", nullable = false)
    private String customerName;

    @Column(name = "customer_phone")
    private String customerPhone;

    @Column(name = "customer_email")
    private String customerEmail;

    @Column(name = "start_datetime", nullable = false)
    private LocalDateTime startDatetime;

    @Column(name = "end_datetime", nullable = false)
    private LocalDateTime endDatetime;

    @Column(name = "status", nullable = false)
    private String status = "CONFIRMED"; // PENDING | CONFIRMED | CANCELLED | COMPLETED | NO_SHOW

    @Column(name = "change_request_type")
    private String changeRequestType; // CANCEL | RESCHEDULE | null: the client has asked the agency for a change

    @Column(name = "change_request_note")
    private String changeRequestNote;

    @Column(name = "change_requested_at")
    private Instant changeRequestedAt;

    @Column(name = "change_requested_by")
    private String changeRequestedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by_name")
    private String decidedByName;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    /** Kept apart from the end time: the customer sees the real length, the diary blocks end + buffer. Older rows have 0 (buffer inside the end). */
    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "rescheduled_count", nullable = false)
    private int rescheduledCount;

    @Column(name = "manage_token", length = 32)
    private String manageToken;
    // The key in the private link in the customer's emails (move or cancel their own booking). Made on first use; cleared when the customer's data is removed.

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    @Column(name = "approval_nudge_count", nullable = false)
    private int approvalNudgeCount;

    @Column(name = "approval_nudged_at")
    private Instant approvalNudgedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static BookAgencyBooking create(UUID tenantId, UUID clientId, UUID resourceId, UUID offeringId,
                                           String bookingNumber, String customerName, String customerPhone,
                                           String customerEmail, LocalDateTime startDatetime, LocalDateTime endDatetime,
                                           String notes) {
        BookAgencyBooking b = new BookAgencyBooking();
        b.tenantId = tenantId;
        b.clientId = clientId;
        b.resourceId = resourceId;
        b.offeringId = offeringId;
        b.bookingNumber = bookingNumber;
        b.customerName = customerName;
        b.customerPhone = customerPhone;
        b.customerEmail = customerEmail;
        b.startDatetime = startDatetime;
        b.endDatetime = endDatetime;
        b.status = "CONFIRMED";
        b.notes = notes;
        b.createdAt = Instant.now();
        b.updatedAt = Instant.now();
        return b;
    }

    /** The client asks the agency to cancel or move this booking. The booking itself does not change. */
    public void requestChange(String type, String note, String byName) {
        this.changeRequestType = type;
        this.changeRequestNote = note;
        this.changeRequestedAt = Instant.now();
        this.changeRequestedBy = byName;
    }

    /** The agency has dealt with the request (or no longer needs it). */
    public void clearChangeRequest() {
        this.changeRequestType = null;
        this.changeRequestNote = null;
        this.changeRequestedAt = null;
        this.changeRequestedBy = null;
    }

    /** Holds the booking until the client approves it. The slot stays taken. Only for a new booking. */
    public void markPending() {
        this.status = "PENDING";
    }

    /** The client (or the agency for the client) approves a waiting booking. */
    public void approve(String byName) {
        if (!"PENDING".equals(status)) {
            throw new IllegalStateException("Only a PENDING booking can be approved");
        }
        this.status = "CONFIRMED";
        this.decidedAt = Instant.now();
        this.decidedByName = byName;
        this.updatedAt = Instant.now();
    }

    /** The client declines a waiting booking: it is cancelled with the reason, and the slot is free again. */
    public void decline(String reason, String byName) {
        if (!"PENDING".equals(status)) {
            throw new IllegalStateException("Only a PENDING booking can be declined");
        }
        this.status = "CANCELLED";
        this.cancelReason = reason;
        this.cancelledAt = Instant.now();
        this.decidedAt = this.cancelledAt;
        this.decidedByName = byName;
        this.updatedAt = Instant.now();
    }

    /** Keeps the in-memory copy in step with a key that was stored with a direct UPDATE, so a later save does not write null over it. */
    public void adoptManageToken(String token) {
        this.manageToken = token;
    }

    /** A waiting or confirmed booking can be cancelled; a cancelled, completed or no-show booking is left as it is. */
    public void cancel(String reason, UUID by) {
        if (!"CONFIRMED".equals(status) && !"PENDING".equals(status)) {
            throw new IllegalStateException("Only a PENDING or CONFIRMED booking can be cancelled");
        }
        clearChangeRequest();
        this.status = "CANCELLED";
        this.cancelReason = reason == null || reason.isBlank() ? null : reason.trim();
        this.cancelledBy = by;
        this.cancelledAt = Instant.now();
        this.updatedBy = by;
        this.updatedAt = Instant.now();
    }

    /** Moves a CONFIRMED booking to another time (and resource). The number stays; the count of moves goes up. */
    public void reschedule(UUID resourceId, LocalDateTime start, LocalDateTime end, int bufferMinutes, UUID by) {
        if (!"CONFIRMED".equals(status) && !"PENDING".equals(status)) {
            throw new IllegalStateException("Only a PENDING or CONFIRMED booking can be rescheduled");
        }
        clearChangeRequest();
        this.resourceId = resourceId;
        this.startDatetime = start;
        this.endDatetime = end;
        this.bufferMinutes = Math.max(0, bufferMinutes);
        this.rescheduledCount++;
        this.reminderSentAt = null; // the new time needs its own reminder
        this.updatedBy = by;
        this.updatedAt = Instant.now();
    }

    public void recordMadeBy(UUID by, int bufferMinutes) {
        this.createdBy = by;
        this.updatedBy = by;
        this.bufferMinutes = Math.max(0, bufferMinutes);
    }

    /** The time this booking blocks the resource until: its end plus the buffer. */
    public LocalDateTime blockedUntil() {
        return endDatetime.plusMinutes(bufferMinutes);
    }

    public void complete() {
        if (!"CONFIRMED".equals(status)) {
            throw new IllegalStateException("Only a CONFIRMED booking can be marked complete");
        }
        this.status = "COMPLETED";
        this.updatedAt = Instant.now();
    }

    public void markNoShow() {
        if (!"CONFIRMED".equals(status)) {
            throw new IllegalStateException("Only a CONFIRMED booking can be marked no-show");
        }
        this.status = "NO_SHOW";
        this.updatedAt = Instant.now();
    }

    /** True while the booking holds its slot: waiting for approval or confirmed. */
    public boolean isActive() {
        return "CONFIRMED".equals(status) || "PENDING".equals(status);
    }

    /** Simple half-open interval overlap check — [start, end) vs [start, end). */
    public boolean overlaps(LocalDateTime otherStart, LocalDateTime otherEnd) {
        return this.startDatetime.isBefore(otherEnd) && otherStart.isBefore(blockedUntil());
    }
}