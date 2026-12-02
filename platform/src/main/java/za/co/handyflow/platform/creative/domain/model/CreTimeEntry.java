package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Hours someone worked on a job, optionally on one task, with the hourly cost rate that applied when it was logged. */
@Entity
@Table(name = "cre_time_entries")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreTimeEntry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(name = "task_id") private UUID taskId;
    @Column(name = "user_id") private UUID userId;
    @Column(name = "work_date", nullable = false) private LocalDate workDate;
    @Column(nullable = false, precision = 5, scale = 2) private BigDecimal hours;
    @Column(name = "hourly_rate", precision = 10, scale = 2) private BigDecimal hourlyRate;
    private String description;
    @Column(nullable = false) private boolean billable = true;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreTimeEntry create(TenantId tenantId, UUID jobId, UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours,
                                      BigDecimal hourlyRate, String description, UUID createdBy) {
        CreTimeEntry e = new CreTimeEntry();
        e.tenantId = tenantId;
        e.jobId = jobId;
        e.taskId = taskId;
        e.userId = userId;
        e.workDate = workDate;
        e.hours = hours;
        e.hourlyRate = hourlyRate;
        e.description = description;
        e.createdBy = createdBy;
        e.createdAt = Instant.now();
        e.updatedAt = e.createdAt;
        return e;
    }

    public void setBillable(boolean billable) { this.billable = billable; }

    public void update(UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours, BigDecimal hourlyRate, String description) {
        this.taskId = taskId;
        this.userId = userId;
        this.workDate = workDate;
        this.hours = hours;
        this.hourlyRate = hourlyRate;
        this.description = description;
        this.updatedAt = Instant.now();
    }
}
