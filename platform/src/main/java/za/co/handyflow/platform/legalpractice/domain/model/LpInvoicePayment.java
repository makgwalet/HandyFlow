package za.co.handyflow.platform.legalpractice.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Money a client paid on an invoice into the firm's business account. Never changed. Money drawn from trust is an {@link LpTrustTransaction}, not one of these. */
@Entity
@Table(name = "lp_invoice_payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LpInvoicePayment {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    /** Empty only without Accounting, and for payments from before the payment window asked. */
    @Column(name = "bank_account_id")
    private UUID bankAccountId;

    private String method;
    private String reference;

    /** One for each opening of the payment window, so that a second click is not a second payment. */
    @Column(name = "request_key")
    private String requestKey;

    @Column(nullable = false)
    private String source = "CAPTURED";

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_by_name")
    private String recordedByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static LpInvoicePayment of(TenantId tenantId, UUID invoiceId, BigDecimal amount, LocalDate on, UUID bankAccountId, String method, String reference, String requestKey,
                                      UUID by, String byName) {
        LpInvoicePayment p = new LpInvoicePayment();
        p.tenantId = tenantId.getValue();
        p.invoiceId = invoiceId;
        p.amount = amount;
        p.paymentDate = on;
        p.bankAccountId = bankAccountId;
        p.method = method;
        p.reference = reference;
        p.requestKey = requestKey;
        p.recordedBy = by;
        p.recordedByName = byName;
        p.createdAt = Instant.now();
        return p;
    }
}
