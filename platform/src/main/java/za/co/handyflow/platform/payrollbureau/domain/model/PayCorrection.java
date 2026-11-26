package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.CorrectionRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pay_corrections")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayCorrection {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "pay_employee_id", nullable = false) private UUID payEmployeeId;
    @Column(name = "employee_name", nullable = false) private String employeeName;
    @Column(name = "correction_number", nullable = false) private String correctionNumber;
    @Column(name = "kind", nullable = false) private String kind;
    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2) private BigDecimal totalAmount;
    @Column(name = "instalments", nullable = false) private int instalments;
    @Column(name = "reason", nullable = false) private String reason;
    @Column(name = "agreement_on_file", nullable = false) private boolean agreementOnFile;
    @Column(name = "status", nullable = false) private String status = CorrectionRules.RAISED;
    @Column(name = "raised_by") private UUID raisedBy;
    @Column(name = "raised_at", nullable = false, updatable = false) private Instant raisedAt = Instant.now();
    @Column(name = "decided_by") private UUID decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note") private String decisionNote;
    @Version private Long version;

    public static PayCorrection raise(UUID tenantId, UUID clientId, UUID employeeId, String employeeName, String number, String kind,
                                      BigDecimal total, int instalments, String reason, boolean agreement, UUID by) {
        PayCorrection c = new PayCorrection();
        c.tenantId = tenantId; c.payClientId = clientId; c.payEmployeeId = employeeId; c.employeeName = employeeName;
        c.correctionNumber = number; c.kind = kind; c.totalAmount = total; c.instalments = instalments; c.reason = reason.trim();
        c.agreementOnFile = agreement && CorrectionRules.RECOVERY.equals(kind); c.raisedBy = by;
        return c;
    }

    public void approve(UUID by, String note) { status = CorrectionRules.APPROVED; decidedBy = by; decidedAt = Instant.now(); decisionNote = blankToNull(note); }
    public void reject(UUID by, String note) { status = CorrectionRules.REJECTED; decidedBy = by; decidedAt = Instant.now(); decisionNote = note.trim(); }
    public void cancel(UUID by, String note) { status = CorrectionRules.CANCELLED; decidedBy = by; decidedAt = Instant.now(); decisionNote = note.trim(); }
    public void complete() { status = CorrectionRules.COMPLETED; }
    public void reopenApproved() { status = CorrectionRules.APPROVED; }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
