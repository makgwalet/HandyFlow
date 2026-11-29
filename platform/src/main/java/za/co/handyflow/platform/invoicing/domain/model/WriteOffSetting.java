package za.co.handyflow.platform.invoicing.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** How a company accounts for VAT and how long it has to claim bad-debt relief. One row per company; the defaults apply until it is set. */
@Entity
@Table(name = "invoice_write_off_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WriteOffSetting {
    @Id @Column(name = "tenant_id") private UUID tenantId;
    @Column(name = "vat_payments_basis", nullable = false) private boolean vatPaymentsBasis;
    @Column(name = "relief_years", nullable = false) private int reliefYears = 5;
    @Column(name = "updated_by") private UUID updatedBy;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    public static WriteOffSetting of(UUID tenantId) {
        WriteOffSetting s = new WriteOffSetting();
        s.tenantId = tenantId;
        return s;
    }

    public void set(boolean paymentsBasis, int years, UUID by) {
        this.vatPaymentsBasis = paymentsBasis; this.reliefYears = years; this.updatedBy = by; this.updatedAt = Instant.now();
    }
}
