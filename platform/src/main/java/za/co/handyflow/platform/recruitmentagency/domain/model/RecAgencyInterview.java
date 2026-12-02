package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** An interview booked for a candidate on a role: when, how long, how, who with, and how it went. */
@Entity
@Table(name = "reca_interviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyInterview {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "requisition_id", nullable = false)
    private UUID requisitionId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "round_number", nullable = false)
    private int roundNumber = 1;

    @Column(name = "kind", nullable = false)
    private String kind; // PHONE | VIDEO | IN_PERSON

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "location")
    private String location;

    @Column(name = "interviewer")
    private String interviewer;

    @Column(name = "status", nullable = false)
    private String status = "SCHEDULED"; // SCHEDULED | DONE | CANCELLED | NO_SHOW

    @Column(name = "outcome_notes", columnDefinition = "TEXT")
    private String outcomeNotes;

    @Column(name = "invite_sent_at")
    private Instant inviteSentAt;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    /** Goes up each time the candidate is told about a change, so their calendar replaces the old entry instead of adding a second. */
    @Column(name = "invite_sequence", nullable = false)
    private int inviteSequence = 0;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static RecAgencyInterview book(UUID tenantId, UUID requisitionId, UUID candidateId, Integer round, String kind, Instant scheduledAt,
                                          Integer minutes, String location, String interviewer, UUID createdBy, String createdByName) {
        RecAgencyInterview i = new RecAgencyInterview();
        i.tenantId = tenantId;
        i.requisitionId = requisitionId;
        i.candidateId = candidateId;
        i.roundNumber = RecAgencyInterviewRules.checkRound(round);
        i.kind = RecAgencyInterviewRules.checkKind(kind);
        i.scheduledAt = scheduledAt;
        i.durationMinutes = RecAgencyInterviewRules.checkMinutes(minutes);
        i.location = blankToNull(location);
        i.interviewer = blankToNull(interviewer);
        i.createdBy = createdBy;
        i.createdByName = createdByName;
        i.createdAt = Instant.now();
        i.updatedAt = i.createdAt;
        return i;
    }

    public void reschedule(Instant newTime, Integer minutes, String kind, String location, String interviewer) {
        RecAgencyInterviewRules.checkStillBooked(status);
        this.scheduledAt = newTime;
        this.durationMinutes = RecAgencyInterviewRules.checkMinutes(minutes == null ? durationMinutes : minutes);
        if (kind != null && !kind.isBlank()) this.kind = RecAgencyInterviewRules.checkKind(kind);
        this.location = blankToNull(location);
        this.interviewer = blankToNull(interviewer);
        this.reminderSentAt = null;
        this.updatedAt = Instant.now();
    }

    /** The candidate has been emailed (an invite, or news of a change). */
    public void markInvited() {
        this.inviteSentAt = Instant.now();
        this.inviteSequence++;
        this.updatedAt = this.inviteSentAt;
    }

    public void markReminded() {
        this.reminderSentAt = Instant.now();
        this.updatedAt = this.reminderSentAt;
    }

    public boolean wasInvited() {
        return inviteSentAt != null;
    }

    public void finish(String newStatus, String notes) {
        RecAgencyInterviewRules.checkStillBooked(status);
        if (!"DONE".equals(newStatus) && !"CANCELLED".equals(newStatus) && !"NO_SHOW".equals(newStatus)) {
            throw new IllegalArgumentException("An interview can be marked done, cancelled or no-show");
        }
        this.status = newStatus;
        this.outcomeNotes = blankToNull(notes);
        this.updatedAt = Instant.now();
    }

    /** Erasure: what was written about the person goes, the booking itself stays so the role's history is whole. */
    public void clearPersonalNotes() {
        this.outcomeNotes = null;
        this.location = null;
        this.updatedAt = Instant.now();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
