package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** The bureau has made a client's tax certificate copies for one period available to the employees. */
@Entity
@Table(name = "pay_certificate_releases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayCertificateRelease {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "period", nullable = false) private String period;
    @Column(name = "tax_year", nullable = false) private int taxYear;
    @Column(name = "released_by") private UUID releasedBy;
    @Column(name = "released_at", nullable = false) private Instant releasedAt = Instant.now();

    public static PayCertificateRelease create(UUID tenantId, UUID clientId, String period, int taxYear, UUID by) {
        PayCertificateRelease r = new PayCertificateRelease();
        r.tenantId = tenantId; r.payClientId = clientId; r.period = period; r.taxYear = taxYear; r.releasedBy = by;
        return r;
    }
}
