package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** What the client asked for, in fields. One per job. */
@Entity
@Table(name = "cre_job_briefs")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreJobBrief {

    @Id @Column(name = "job_id") private UUID jobId;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    private String objectives;
    @Column(name = "target_audience") private String targetAudience;
    @Column(name = "key_message")     private String keyMessage;
    private String tone;
    private String deliverables;
    @Column(name = "reference_notes") private String referenceNotes;
    private String constraints;
    @Column(name = "approver_name")   private String approverName;
    @Column(name = "approver_email")  private String approverEmail;
    @Column(name = "updated_by")      private UUID updatedBy;
    @Column(name = "updated_at")      private Instant updatedAt;

    @Version private Long version;

    public static CreJobBrief forJob(UUID jobId, TenantId tenantId) {
        CreJobBrief b = new CreJobBrief();
        b.jobId = jobId;
        b.tenantId = tenantId;
        b.updatedAt = Instant.now();
        return b;
    }

    /** Replaces every field: the brief is edited as a whole, so a field left empty is cleared. */
    public void replace(String objectives, String targetAudience, String keyMessage, String tone, String deliverables,
                        String referenceNotes, String constraints, String approverName, String approverEmail, UUID updatedBy) {
        this.objectives     = objectives;
        this.targetAudience = targetAudience;
        this.keyMessage     = keyMessage;
        this.tone           = tone;
        this.deliverables   = deliverables;
        this.referenceNotes = referenceNotes;
        this.constraints    = constraints;
        this.approverName   = approverName;
        this.approverEmail  = approverEmail;
        this.updatedBy      = updatedBy;
        this.updatedAt      = Instant.now();
    }
}
