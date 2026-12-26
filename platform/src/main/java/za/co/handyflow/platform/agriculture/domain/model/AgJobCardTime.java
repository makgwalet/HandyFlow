package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Hours a person worked on a job card on one day. A record of time only: payroll and farm costing do not read it. A line cannot be
 * edited; while the card is still being worked it can be removed and entered again.
 */
@Entity
@Table(name = "ag_job_card_time")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgJobCardTime {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_card_id", nullable = false)
    private UUID jobCardId;

    @Column(name = "worker_id")
    private UUID workerId;

    @Column(name = "worker_name")
    private String workerName;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal hours;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static AgJobCardTime create(TenantId tenantId, UUID jobCardId, UUID workerId, String workerName, LocalDate workDate,
                                       BigDecimal hours, String note) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (jobCardId == null) throw new IllegalArgumentException("jobCardId is required");
        AgJobCardTime t = new AgJobCardTime();
        t.tenantId = tenantId;
        t.jobCardId = jobCardId;
        t.workerId = workerId;
        t.workerName = workerName;
        t.workDate = workDate;
        t.hours = AgJobCardRules.hours(hours);
        t.note = AgJobCardRules.note(note, false, "a note");
        t.createdAt = Instant.now();
        return t;
    }
}
