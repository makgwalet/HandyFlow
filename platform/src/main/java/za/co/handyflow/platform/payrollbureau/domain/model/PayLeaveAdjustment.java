package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "pay_leave_adjustments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayLeaveAdjustment {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "pay_employee_id", nullable = false) private UUID payEmployeeId;
    @Column(name = "leave_type_id", nullable = false) private UUID leaveTypeId;
    @Column(name = "days", nullable = false, precision = 6, scale = 2) private BigDecimal days;
    @Column(name = "reason", nullable = false) private String reason;
    @Column(name = "effective_on", nullable = false) private LocalDate effectiveOn;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    public static PayLeaveAdjustment create(UUID tenantId, UUID clientId, UUID employeeId, UUID typeId, BigDecimal days, String reason, LocalDate on, UUID by) {
        PayLeaveAdjustment a = new PayLeaveAdjustment();
        a.tenantId = tenantId; a.payClientId = clientId; a.payEmployeeId = employeeId; a.leaveTypeId = typeId;
        a.days = days; a.reason = reason.trim(); a.effectiveOn = on; a.createdBy = by;
        return a;
    }
}
