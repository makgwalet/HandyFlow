package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "pay_leave_types")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayLeaveType {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "code", nullable = false) private String code;
    @Column(name = "name", nullable = false) private String name;
    @Column(name = "days_per_year", nullable = false, precision = 5, scale = 2) private BigDecimal daysPerYear;
    @Column(name = "paid", nullable = false) private boolean paid = true;
    @Version private Long version;

    public static PayLeaveType create(UUID tenantId, UUID clientId, String code, String name, BigDecimal daysPerYear, boolean paid) {
        PayLeaveType t = new PayLeaveType();
        t.tenantId = tenantId; t.payClientId = clientId; t.code = code; t.name = name.trim(); t.daysPerYear = daysPerYear; t.paid = paid;
        return t;
    }

    public void change(String name, BigDecimal daysPerYear, boolean paid) { this.name = name.trim(); this.daysPerYear = daysPerYear; this.paid = paid; }
}
