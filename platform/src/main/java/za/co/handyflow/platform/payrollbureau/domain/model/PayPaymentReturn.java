package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A payment the bank returned for one employee, followed until it is paid again. */
@Entity
@Table(name = "pay_payment_returns")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayPaymentReturn {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_run_id", nullable = false) private UUID payRunId;
    @Column(name = "bank_file_id", nullable = false) private UUID bankFileId;
    @Column(name = "pay_employee_id", nullable = false) private UUID payEmployeeId;
    @Column(name = "employee_name", nullable = false) private String employeeName;
    @Column(name = "amount", nullable = false, precision = 15, scale = 2) private BigDecimal amount;
    @Column(name = "reason", nullable = false) private String reason;
    @Column(name = "status", nullable = false) private String status = "RETURNED"; // RETURNED | REPAID
    @Column(name = "returned_at", nullable = false, updatable = false) private Instant returnedAt = Instant.now();
    @Column(name = "returned_by") private UUID returnedBy;
    @Column(name = "repaid_on") private LocalDate repaidOn;
    @Column(name = "repaid_at") private Instant repaidAt;
    @Column(name = "repaid_by") private UUID repaidBy;
    @Column(name = "repaid_reference") private String repaidReference;
    @Version private Long version;

    public static PayPaymentReturn record(UUID tenantId, UUID runId, UUID fileId, UUID employeeId, String name, BigDecimal amount, String reason, UUID by) {
        PayPaymentReturn r = new PayPaymentReturn();
        r.tenantId = tenantId; r.payRunId = runId; r.bankFileId = fileId; r.payEmployeeId = employeeId; r.employeeName = name;
        r.amount = amount; r.reason = reason.trim(); r.returnedBy = by;
        return r;
    }

    public void repay(UUID by, LocalDate on, String reference) { status = "REPAID"; repaidBy = by; repaidOn = on; repaidAt = Instant.now(); repaidReference = reference.trim(); }
}
