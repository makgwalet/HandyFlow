package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A piece of work on a job, optionally under a milestone. TODO, IN_PROGRESS or DONE. */
@Entity
@Table(name = "cre_tasks")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreTask {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(name = "milestone_id") private UUID milestoneId;
    @Column(nullable = false) private String title;
    private String description;
    @Column(nullable = false) private String status = "TODO";
    @Column(name = "assigned_to") private UUID assignedTo;
    @Column(name = "due_date") private LocalDate dueDate;
    @Column(name = "estimated_hours", precision = 7, scale = 2) private BigDecimal estimatedHours;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "sort_order") private int sortOrder;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreTask create(TenantId tenantId, UUID jobId, UUID milestoneId, String title, String description, UUID assignedTo,
                                 LocalDate dueDate, BigDecimal estimatedHours, int sortOrder, UUID createdBy) {
        CreTask t = new CreTask();
        t.tenantId = tenantId;
        t.jobId = jobId;
        t.milestoneId = milestoneId;
        t.title = title;
        t.description = description;
        t.assignedTo = assignedTo;
        t.dueDate = dueDate;
        t.estimatedHours = estimatedHours;
        t.sortOrder = sortOrder;
        t.createdBy = createdBy;
        t.createdAt = Instant.now();
        t.updatedAt = t.createdAt;
        return t;
    }

    /** Replaces the editable details; the status is changed separately. */
    public void update(UUID milestoneId, String title, String description, UUID assignedTo, LocalDate dueDate, BigDecimal estimatedHours) {
        this.milestoneId = milestoneId;
        this.title = title;
        this.description = description;
        this.assignedTo = assignedTo;
        this.dueDate = dueDate;
        this.estimatedHours = estimatedHours;
        touch();
    }

    public void setStatus(String status) {
        this.status = status;
        this.completedAt = "DONE".equals(status) ? Instant.now() : null;
        touch();
    }

    public boolean isDone() { return "DONE".equals(status); }

    private void touch() { this.updatedAt = Instant.now(); }
}
