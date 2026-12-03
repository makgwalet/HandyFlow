package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** One temp's hours for one week (Monday to Sunday). DRAFT -> SUBMITTED -> APPROVED, or REJECTED and back to be corrected. */
@Entity
@Table(name = "reca_timesheets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyTimesheet {

    @Id
    private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "assignment_id", nullable = false) private UUID assignmentId;
    @Column(name = "week_start", nullable = false) private LocalDate weekStart;
    @Column(name = "hours_mon", nullable = false) private BigDecimal hoursMon = BigDecimal.ZERO;
    @Column(name = "hours_tue", nullable = false) private BigDecimal hoursTue = BigDecimal.ZERO;
    @Column(name = "hours_wed", nullable = false) private BigDecimal hoursWed = BigDecimal.ZERO;
    @Column(name = "hours_thu", nullable = false) private BigDecimal hoursThu = BigDecimal.ZERO;
    @Column(name = "hours_fri", nullable = false) private BigDecimal hoursFri = BigDecimal.ZERO;
    @Column(name = "hours_sat", nullable = false) private BigDecimal hoursSat = BigDecimal.ZERO;
    @Column(name = "hours_sun", nullable = false) private BigDecimal hoursSun = BigDecimal.ZERO;
    @Column(name = "status", nullable = false) private String status = RecAgencyTempRules.DRAFT;
    @Column(name = "notes") private String notes;
    @Column(name = "submitted_at") private Instant submittedAt;
    @Column(name = "decided_by_name") private String decidedByName;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "reject_reason") private String rejectReason;
    @Column(name = "regular_hours") private BigDecimal regularHours;
    @Column(name = "overtime_hours") private BigDecimal overtimeHours;
    @Column(name = "holiday_mask", nullable = false) private int holidayMask = 0;
    @Column(name = "sunday_hours") private BigDecimal sundayHours;
    @Column(name = "holiday_hours") private BigDecimal holidayHours;
    @Column(name = "pay_amount") private BigDecimal payAmount;
    @Column(name = "bill_amount") private BigDecimal billAmount;
    /** The client's answer through the portal: CONFIRMED or DISPUTED; empty until they answer. Cleared when the hours change or are resubmitted. */
    @Column(name = "client_response") private String clientResponse;
    @Column(name = "client_response_name") private String clientResponseName;
    @Column(name = "client_response_at") private Instant clientResponseAt;
    @Column(name = "client_comment") private String clientComment;
    /** The invoice that billed this week; empty until it is invoiced. */
    @Column(name = "invoice_id") private UUID invoiceId;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Version private Long version;

    public static RecAgencyTimesheet start(UUID tenantId, UUID assignmentId, LocalDate weekStart) {
        RecAgencyTimesheet t = new RecAgencyTimesheet();
        t.tenantId = tenantId;
        t.assignmentId = assignmentId;
        t.weekStart = weekStart;
        t.createdAt = Instant.now();
        t.updatedAt = t.createdAt;
        return t;
    }

    public List<BigDecimal> hours() {
        return List.of(hoursMon, hoursTue, hoursWed, hoursThu, hoursFri, hoursSat, hoursSun);
    }

    /** Replaces the hours. Only a draft or a rejected week can change; changing a rejected one makes it a draft again. */
    public void saveHours(List<BigDecimal> hours, String notes) {
        saveHours(hours, notes, holidayMask);
    }

    /** {@code holidayMask}: days marked as public holidays on top of the built-in calendar (see RecAgencyTempRules.maskOf). */
    public void saveHours(List<BigDecimal> hours, String notes, int holidayMask) {
        if (!RecAgencyTempRules.editable(status)) throw new IllegalStateException("A " + status.toLowerCase() + " timesheet cannot be changed");
        RecAgencyTempRules.checkHours(hours);
        if (notes != null && notes.length() > 500) throw new IllegalArgumentException("Notes are too long (500 characters at most)");
        hoursMon = hours.get(0); hoursTue = hours.get(1); hoursWed = hours.get(2); hoursThu = hours.get(3);
        hoursFri = hours.get(4); hoursSat = hours.get(5); hoursSun = hours.get(6);
        this.holidayMask = holidayMask;
        this.notes = notes == null || notes.isBlank() ? null : notes.trim();
        clearClientResponse();
        if (RecAgencyTempRules.REJECTED.equals(status)) { status = RecAgencyTempRules.DRAFT; rejectReason = null; decidedAt = null; decidedByName = null; }
        updatedAt = Instant.now();
    }

    public void submit() {
        if (!RecAgencyTempRules.editable(status)) throw new IllegalStateException("Only a draft timesheet can be submitted");
        if (RecAgencyTempRules.total(hours()).signum() == 0) throw new IllegalArgumentException("There are no hours on this timesheet");
        status = RecAgencyTempRules.SUBMITTED;
        clearClientResponse();
        submittedAt = Instant.now();
        updatedAt = submittedAt;
    }

    /** Approves and freezes what the week is worth. */
    public void approve(String by, RecAgencyTempRules.Amounts amounts) {
        if (!RecAgencyTempRules.SUBMITTED.equals(status)) throw new IllegalStateException("Only a submitted timesheet can be approved");
        if (RecAgencyTempRules.DISPUTED.equals(clientResponse)) throw new IllegalStateException("The client has disputed these hours: correct them and send the week back, or ask the client to confirm");
        status = RecAgencyTempRules.APPROVED;
        decidedByName = by;
        decidedAt = Instant.now();
        regularHours = amounts.regularHours();
        overtimeHours = amounts.overtimeHours();
        sundayHours = amounts.sundayHours();
        holidayHours = amounts.holidayHours();
        payAmount = amounts.payAmount();
        billAmount = amounts.billAmount();
        rejectReason = null;
        updatedAt = decidedAt;
    }

    /** The client confirms the hours as worked. Only a submitted week can be answered; the client may change their answer until it is approved. */
    public void clientConfirm(String by) {
        answer(RecAgencyTempRules.CONFIRMED, by, null);
    }

    public void clientDispute(String by, String comment) {
        if (comment == null || comment.isBlank()) throw new IllegalArgumentException("Say what is wrong with the hours");
        if (comment.trim().length() > 500) throw new IllegalArgumentException("The comment is too long (500 characters at most)");
        answer(RecAgencyTempRules.DISPUTED, by, comment.trim());
    }

    private void answer(String response, String by, String comment) {
        if (!RecAgencyTempRules.SUBMITTED.equals(status)) throw new IllegalStateException("Only a week that is waiting for approval can be answered");
        clientResponse = response;
        clientResponseName = by == null || by.isBlank() ? "Client" : (by.length() > 200 ? by.substring(0, 200) : by);
        clientResponseAt = Instant.now();
        clientComment = comment;
        updatedAt = clientResponseAt;
    }

    private void clearClientResponse() {
        clientResponse = null; clientResponseName = null; clientResponseAt = null; clientComment = null;
    }

    public void markInvoiced(UUID invoice) {
        if (!RecAgencyTempRules.APPROVED.equals(status)) throw new IllegalStateException("Only an approved timesheet can be invoiced");
        if (invoiceId != null) throw new IllegalStateException("This timesheet has already been invoiced");
        invoiceId = invoice;
        updatedAt = Instant.now();
    }

    public void reject(String by, String reason) {
        if (!RecAgencyTempRules.SUBMITTED.equals(status)) throw new IllegalStateException("Only a submitted timesheet can be sent back");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Say what needs correcting");
        if (reason.trim().length() > 500) throw new IllegalArgumentException("The reason is too long (500 characters at most)");
        status = RecAgencyTempRules.REJECTED;
        decidedByName = by;
        decidedAt = Instant.now();
        rejectReason = reason.trim();
        updatedAt = decidedAt;
    }
}
