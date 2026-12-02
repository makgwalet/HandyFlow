package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A candidate being considered for a requisition, before anything is sent to the client. Becomes a placement only when submitted. */
@Entity
@Table(name = "reca_applications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyApplication {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "requisition_id", nullable = false)
    private UUID requisitionId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "stage", nullable = false)
    private String stage = "APPLIED"; // APPLIED | SCREENING | SHORTLISTED | SUBMITTED | REJECTED | WITHDRAWN

    @Column(name = "source")
    private String source;

    @Column(name = "screening_score")
    private Integer screeningScore;

    @Column(name = "screening_notes", columnDefinition = "TEXT")
    private String screeningNotes;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "placement_id")
    private UUID placementId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static RecAgencyApplication create(UUID tenantId, UUID requisitionId, UUID candidateId, String source, UUID createdBy) {
        RecAgencyApplication a = new RecAgencyApplication();
        a.tenantId = tenantId;
        a.requisitionId = requisitionId;
        a.candidateId = candidateId;
        a.source = source;
        a.createdBy = createdBy;
        a.createdAt = Instant.now();
        a.updatedAt = Instant.now();
        return a;
    }

    public void screen(Integer score, String notes) {
        this.screeningScore = score;
        this.screeningNotes = notes;
        this.updatedAt = Instant.now();
    }

    public void moveTo(String newStage, String reason) {
        this.stage = newStage;
        if ("REJECTED".equals(newStage)) this.rejectionReason = reason;
        this.updatedAt = Instant.now();
    }

    public void markSubmitted(UUID placementId) {
        this.stage = "SUBMITTED";
        this.placementId = placementId;
        this.updatedAt = Instant.now();
    }
}
