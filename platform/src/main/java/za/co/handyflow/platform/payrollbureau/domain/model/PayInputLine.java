package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One thing the client asks for: a pay item, a new starter, a leaver, or a salary or bank change. */
@Entity
@Table(name = "pay_input_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayInputLine {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "period_id", nullable = false) private UUID periodId;
    @Column(name = "line_type", nullable = false) private String lineType; // VARIABLE_PAY | STARTER | LEAVER | CHANGE
    @Column(name = "status", nullable = false) private String status = "PENDING"; // PENDING | ACCEPTED | REJECTED
    @Column(name = "employee_id") private UUID employeeId;
    @Column(name = "component_id") private UUID componentId;
    @Column(name = "amount") private BigDecimal amount;
    @Column(name = "first_name") private String firstName;
    @Column(name = "last_name") private String lastName;
    @Column(name = "id_number") private String idNumber;
    @Column(name = "tax_number") private String taxNumber;
    @Column(name = "start_date") private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @Column(name = "gross_salary") private BigDecimal grossSalary;
    @Column(name = "bank_name") private String bankName;
    @Column(name = "bank_account_number") private String bankAccountNumber;
    @Column(name = "bank_branch_code") private String bankBranchCode;
    @Column(name = "note") private String note;
    @Column(name = "decided_by") private UUID decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "reject_reason") private String rejectReason;
    @Column(name = "applied_note") private String appliedNote;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Version private Long version;

    public static PayInputLine create(UUID tenantId, UUID periodId, String type) {
        PayInputLine l = new PayInputLine();
        l.tenantId = tenantId; l.periodId = periodId; l.lineType = type;
        return l;
    }

    public PayInputLine employee(UUID employeeId) { this.employeeId = employeeId; return this; }
    public PayInputLine pay(UUID componentId, BigDecimal amount) { this.componentId = componentId; this.amount = amount; return this; }
    public PayInputLine person(String first, String last, String idNumber, String taxNumber) { firstName = first; lastName = last; this.idNumber = idNumber; this.taxNumber = taxNumber; return this; }
    public PayInputLine dates(LocalDate start, LocalDate end) { startDate = start; endDate = end; return this; }
    public PayInputLine salary(BigDecimal gross) { grossSalary = gross; return this; }
    public PayInputLine bank(String name, String account, String branch) { bankName = name; bankAccountNumber = account; bankBranchCode = branch; return this; }
    public PayInputLine note(String note) { this.note = note; return this; }

    public void accept(UUID by, String applied) { status = "ACCEPTED"; decidedBy = by; decidedAt = Instant.now(); appliedNote = applied; }
    public void reject(UUID by, String reason) { status = "REJECTED"; decidedBy = by; decidedAt = Instant.now(); rejectReason = reason; }
}
