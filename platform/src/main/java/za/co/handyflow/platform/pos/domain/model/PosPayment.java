package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One tender of a sale or refund (phase 1B-3). Rows are inserted, never edited; the only change allowed is
 * {@link #reverse()} when the sale is voided. Written only for tenants that turn on record_payments.
 */
@Entity
@Table(name = "pos_payments")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosPayment {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "transaction_id", nullable = false) private UUID transactionId;
    @Column(nullable = false, length = 8)  private String direction;
    @Column(nullable = false, length = 10) private String method;

    @Column(nullable = false, precision = 15, scale = 2)          private BigDecimal amount;
    @Column(name = "amount_tendered", precision = 15, scale = 2)  private BigDecimal amountTendered;

    @Column(nullable = false, length = 20) private String provider = "MANUAL";
    @Column(name = "provider_ref", length = 100) private String providerRef;
    @Column(nullable = false, length = 10) private String status = "CONFIRMED";

    @Column(name = "original_payment_id") private UUID originalPaymentId;
    @Column(name = "session_id")          private UUID sessionId;
    @Column(name = "till_id")             private UUID tillId;
    @Column(name = "created_by")          private UUID createdBy;

    @Version private Long version;

    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    public static PosPayment forSale(TenantId tenantId, UUID transactionId, String method, BigDecimal amount,
                                     BigDecimal amountTendered, String providerRef, UUID sessionId, UUID tillId, UUID createdBy) {
        return create(tenantId, transactionId, "SALE", method, amount, amountTendered, providerRef, null, sessionId, tillId, createdBy);
    }

    public static PosPayment forRefund(TenantId tenantId, UUID transactionId, String method, BigDecimal amount,
                                       String providerRef, UUID originalPaymentId, UUID sessionId, UUID tillId, UUID createdBy) {
        return create(tenantId, transactionId, "REFUND", method, amount, null, providerRef, originalPaymentId, sessionId, tillId, createdBy);
    }

    private static PosPayment create(TenantId tenantId, UUID transactionId, String direction, String method, BigDecimal amount,
                                     BigDecimal amountTendered, String providerRef, UUID originalPaymentId,
                                     UUID sessionId, UUID tillId, UUID createdBy) {
        PosPayment p = new PosPayment();
        p.tenantId          = tenantId;
        p.transactionId     = transactionId;
        p.direction         = direction;
        p.method            = method;
        p.amount            = amount;
        p.amountTendered    = amountTendered;
        p.providerRef       = providerRef;
        p.originalPaymentId = originalPaymentId;
        p.sessionId         = sessionId;
        p.tillId            = tillId;
        p.createdBy         = createdBy;
        p.createdAt         = Instant.now();
        p.updatedAt         = Instant.now();
        return p;
    }

    /** A voided sale's payments are reversed once; reversing again changes nothing. */
    public void reverse() {
        if ("REVERSED".equals(status)) return;
        this.status    = "REVERSED";
        this.updatedAt = Instant.now();
    }
}
