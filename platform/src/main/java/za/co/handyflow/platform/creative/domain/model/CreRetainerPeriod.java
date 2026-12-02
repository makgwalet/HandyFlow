package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A month of a retainer that has been invoiced, with the figures it was billed on. Never changed. */
@Entity
@Table(name = "cre_retainer_periods")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreRetainerPeriod {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "retainer_id", nullable = false, updatable = false) private UUID retainerId;
    @Column(nullable = false, updatable = false) private LocalDate period;
    @Column(nullable = false, precision = 12, scale = 2, updatable = false) private BigDecimal fee;
    @Column(name = "included_hours", precision = 7, scale = 2, updatable = false) private BigDecimal includedHours;
    @Column(name = "hours_used", nullable = false, precision = 9, scale = 2, updatable = false) private BigDecimal hoursUsed;
    @Column(name = "overage_hours", nullable = false, precision = 9, scale = 2, updatable = false) private BigDecimal overageHours;
    @Column(name = "overage_amount", nullable = false, precision = 12, scale = 2, updatable = false) private BigDecimal overageAmount;
    @Column(name = "invoice_id", nullable = false, updatable = false) private UUID invoiceId;
    @Column(name = "invoice_number", updatable = false) private String invoiceNumber;
    @Column(name = "billed_by", updatable = false) private UUID billedBy;
    @Column(name = "billed_at", updatable = false) private Instant billedAt;

    public static CreRetainerPeriod create(TenantId tenantId, UUID retainerId, LocalDate period, BigDecimal fee, BigDecimal includedHours, BigDecimal hoursUsed,
                                           BigDecimal overageHours, BigDecimal overageAmount, UUID invoiceId, String invoiceNumber, UUID billedBy) {
        CreRetainerPeriod p = new CreRetainerPeriod();
        p.tenantId = tenantId;
        p.retainerId = retainerId;
        p.period = period;
        p.fee = fee;
        p.includedHours = includedHours;
        p.hoursUsed = hoursUsed;
        p.overageHours = overageHours;
        p.overageAmount = overageAmount;
        p.invoiceId = invoiceId;
        p.invoiceNumber = invoiceNumber;
        p.billedBy = billedBy;
        p.billedAt = Instant.now();
        return p;
    }
}
