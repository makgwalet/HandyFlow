package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.ExceptionRules;

import java.time.Instant;
import java.util.UUID;

/** One run-review finding kept so it can be explained or tracked until it is fixed. */
@Entity
@Table(name = "pay_run_exceptions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayRunException {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_run_id", nullable = false) private UUID payRunId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "stage", nullable = false) private String stage;
    @Column(name = "severity", nullable = false) private String severity;
    @Column(name = "code", nullable = false) private String code;
    @Column(name = "employee_id") private UUID employeeId;
    @Column(name = "employee_key", nullable = false) private UUID employeeKey;
    @Column(name = "employee_name") private String employeeName;
    @Column(name = "message", nullable = false) private String message;
    @Column(name = "status", nullable = false) private String status = ExceptionRules.OPEN;
    @Column(name = "note") private String note;
    @Column(name = "explained_by") private UUID explainedBy;
    @Column(name = "explained_by_name") private String explainedByName;
    @Column(name = "explained_at") private Instant explainedAt;
    @Column(name = "first_seen_at", nullable = false, updatable = false) private Instant firstSeenAt = Instant.now();
    @Column(name = "last_seen_at", nullable = false) private Instant lastSeenAt = Instant.now();
    @Column(name = "cleared_at") private Instant clearedAt;
    @Version private Long version;

    public static PayRunException seen(UUID tenantId, UUID runId, UUID clientId, String stage, String severity, String code,
                                       UUID employeeId, String employeeName, String message) {
        PayRunException e = new PayRunException();
        e.tenantId = tenantId; e.payRunId = runId; e.payClientId = clientId; e.stage = stage; e.severity = severity;
        e.code = code; e.employeeId = employeeId; e.employeeKey = ExceptionRules.employeeKey(employeeId);
        e.employeeName = employeeName; e.message = message;
        return e;
    }

    /** Still reported: keep the latest wording and severity. */
    public void refresh(String severity, String employeeName, String message) {
        this.severity = severity; this.employeeName = employeeName; this.message = message; this.lastSeenAt = Instant.now();
    }

    public void clear() { status = ExceptionRules.CLEARED; clearedAt = Instant.now(); }

    /** Came back after being fixed: starts again, and any earlier explanation is dropped. */
    public void reopenAfterClear() { status = ExceptionRules.OPEN; clearedAt = null; note = null; explainedBy = null; explainedByName = null; explainedAt = null; lastSeenAt = Instant.now(); }

    public void explain(String note, UUID by, String byName) {
        this.status = ExceptionRules.EXPLAINED; this.note = note.trim(); this.explainedBy = by; this.explainedByName = byName; this.explainedAt = Instant.now();
    }

    public void withdraw() { status = ExceptionRules.OPEN; note = null; explainedBy = null; explainedByName = null; explainedAt = null; }
}
