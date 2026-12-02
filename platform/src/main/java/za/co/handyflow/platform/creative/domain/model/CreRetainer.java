package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A monthly agreement with a customer: a fee, optionally some included hours, and a rate for hours beyond them. Amounts exclude VAT. */
@Entity
@Table(name = "cre_retainers")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreRetainer {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "customer_id", nullable = false) private UUID customerId;
    @Column(name = "client_name", nullable = false) private String clientName;
    @Column(nullable = false) private String title;
    @Column(name = "monthly_fee", nullable = false, precision = 12, scale = 2) private BigDecimal monthlyFee;
    @Column(name = "included_hours", precision = 7, scale = 2) private BigDecimal includedHours;
    @Column(name = "overage_rate", precision = 10, scale = 2) private BigDecimal overageRate;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    private String notes;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreRetainer create(TenantId tenantId, UUID customerId, String clientName, String title, BigDecimal monthlyFee, BigDecimal includedHours,
                                     BigDecimal overageRate, LocalDate startDate, LocalDate endDate, String notes, UUID createdBy) {
        CreRetainer r = new CreRetainer();
        r.tenantId = tenantId;
        r.customerId = customerId;
        r.clientName = clientName;
        r.title = title;
        r.monthlyFee = monthlyFee;
        r.includedHours = includedHours;
        r.overageRate = overageRate;
        r.startDate = startDate;
        r.endDate = endDate;
        r.notes = notes;
        r.createdBy = createdBy;
        r.createdAt = Instant.now();
        r.updatedAt = r.createdAt;
        return r;
    }

    /** Changes apply to months not yet invoiced; invoiced months keep the figures they were billed with. */
    public void update(String title, BigDecimal monthlyFee, BigDecimal includedHours, BigDecimal overageRate, LocalDate endDate, String notes) {
        this.title = title;
        this.monthlyFee = monthlyFee;
        this.includedHours = includedHours;
        this.overageRate = overageRate;
        this.endDate = endDate;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }
}
