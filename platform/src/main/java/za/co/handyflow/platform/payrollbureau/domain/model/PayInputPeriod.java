package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** What a client sends for one pay period: lines plus a note. Open until the client submits; closed by the bureau. */
@Entity
@Table(name = "pay_input_periods")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayInputPeriod {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "period_start", nullable = false) private LocalDate periodStart;
    @Column(name = "period_end", nullable = false) private LocalDate periodEnd;
    @Column(name = "pay_date", nullable = false) private LocalDate payDate;
    @Column(name = "cutoff_date") private LocalDate cutoffDate;
    @Column(name = "status", nullable = false) private String status = "OPEN"; // OPEN | SUBMITTED | CLOSED
    @Column(name = "notes") private String notes;
    @Column(name = "submitted_at") private Instant submittedAt;
    @Column(name = "submitted_by") private UUID submittedBy;
    @Column(name = "opened_by") private UUID openedBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();
    @Version private Long version;

    public static PayInputPeriod open(UUID tenantId, UUID clientId, LocalDate start, LocalDate end, LocalDate payDate, LocalDate cutoff, UUID openedBy) {
        PayInputPeriod p = new PayInputPeriod();
        p.tenantId = tenantId; p.payClientId = clientId; p.periodStart = start; p.periodEnd = end;
        p.payDate = payDate; p.cutoffDate = cutoff; p.openedBy = openedBy;
        return p;
    }

    public void setNotes(String notes) { this.notes = notes; touch(); }
    public void submit(UUID portalUser) { status = "SUBMITTED"; submittedAt = Instant.now(); submittedBy = portalUser; touch(); }
    public void reopen() { status = "OPEN"; submittedAt = null; submittedBy = null; touch(); }
    public void close() { status = "CLOSED"; touch(); }
    public void setCutoff(LocalDate d) { cutoffDate = d; touch(); }
    private void touch() { updatedAt = Instant.now(); }
}
