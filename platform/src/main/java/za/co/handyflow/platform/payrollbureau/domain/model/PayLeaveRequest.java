package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.LeaveRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "pay_leave_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayLeaveRequest {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "pay_employee_id", nullable = false) private UUID payEmployeeId;
    @Column(name = "employee_name", nullable = false) private String employeeName;
    @Column(name = "leave_type_id", nullable = false) private UUID leaveTypeId;
    @Column(name = "leave_type_name", nullable = false) private String leaveTypeName;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "days", nullable = false, precision = 5, scale = 2) private BigDecimal days;
    @Column(name = "status", nullable = false) private String status = LeaveRules.REQUESTED;
    @Column(name = "source", nullable = false) private String source;
    @Column(name = "note") private String note;
    @Column(name = "over_balance", nullable = false) private boolean overBalance;
    @Column(name = "requested_by") private UUID requestedBy;
    @Column(name = "requested_at", nullable = false, updatable = false) private Instant requestedAt = Instant.now();
    @Column(name = "decided_by") private UUID decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note") private String decisionNote;
    @Version private Long version;

    public static PayLeaveRequest create(UUID tenantId, UUID clientId, PayEmployee emp, PayLeaveType type, LocalDate start, LocalDate end,
                                         BigDecimal days, String source, String note, boolean over, UUID by) {
        PayLeaveRequest r = new PayLeaveRequest();
        r.tenantId = tenantId; r.payClientId = clientId; r.payEmployeeId = emp.getId(); r.employeeName = emp.getFullName();
        r.leaveTypeId = type.getId(); r.leaveTypeName = type.getName(); r.startDate = start; r.endDate = end; r.days = days;
        r.source = source; r.note = note == null || note.isBlank() ? null : note.trim(); r.overBalance = over; r.requestedBy = by;
        return r;
    }

    public void approve(UUID by, String note) { status = LeaveRules.APPROVED; stamp(by, note); }
    public void reject(UUID by, String note) { status = LeaveRules.REJECTED; stamp(by, note); }
    public void cancel(UUID by, String note) { status = LeaveRules.CANCELLED; stamp(by, note); }
    private void stamp(UUID by, String note) { decidedBy = by; decidedAt = Instant.now(); decisionNote = note == null || note.isBlank() ? null : note.trim(); }
}
