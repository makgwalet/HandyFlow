package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Money paid back to a client after a paid invoice was credited. Never edited once recorded. */
@Entity
@Table(name = "reca_refunds")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyRefund {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "refunded_on", nullable = false)
    private LocalDate refundedOn;

    @Column(name = "method", nullable = false)
    private String method;

    @Column(name = "reference")
    private String reference;

    @Column(name = "bank_account_id")
    private UUID bankAccountId;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_by_name")
    private String recordedByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RecAgencyRefund record(UUID tenantId, UUID invoiceId, BigDecimal amount, LocalDate refundedOn, String method,
                                         String reference, UUID bankAccountId, UUID recordedBy, String recordedByName) {
        RecAgencyRefund r = new RecAgencyRefund();
        r.tenantId = tenantId;
        r.invoiceId = invoiceId;
        r.amount = amount;
        r.refundedOn = refundedOn;
        r.method = method;
        r.reference = reference;
        r.bankAccountId = bankAccountId;
        r.recordedBy = recordedBy;
        r.recordedByName = recordedByName;
        r.createdAt = Instant.now();
        return r;
    }
}
