package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A stage of a job. OPEN until every task under it is done and someone marks it DONE. */
@Entity
@Table(name = "cre_milestones")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreMilestone {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(nullable = false) private String title;
    @Column(name = "due_date") private LocalDate dueDate;
    @Column(nullable = false) private String status = "OPEN";
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "sort_order") private int sortOrder;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreMilestone create(TenantId tenantId, UUID jobId, String title, LocalDate dueDate, int sortOrder, UUID createdBy) {
        CreMilestone m = new CreMilestone();
        m.tenantId = tenantId;
        m.jobId = jobId;
        m.title = title;
        m.dueDate = dueDate;
        m.sortOrder = sortOrder;
        m.createdBy = createdBy;
        m.createdAt = Instant.now();
        m.updatedAt = m.createdAt;
        return m;
    }

    public void update(String title, LocalDate dueDate) { this.title = title; this.dueDate = dueDate; touch(); }
    public void complete() { this.status = "DONE"; this.completedAt = Instant.now(); touch(); }
    public void reopen() { this.status = "OPEN"; this.completedAt = null; touch(); }
    public boolean isDone() { return "DONE".equals(status); }

    private void touch() { this.updatedAt = Instant.now(); }
}
