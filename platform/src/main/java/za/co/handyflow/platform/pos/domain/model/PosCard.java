package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A gift card or store credit (G2). The code itself is never held: only its keyed hash and last four. The balance is a cache of the sum of the
 * card's entries and, like the status and lookup fields, is changed only by the guarded queries on the repository (G3 onward), under a row lock,
 * together with the entry that explains the change. The columns are therefore not writable from the entity.
 */
@Entity
@Table(name = "pos_cards")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosCard {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(nullable = false, length = 14)                       private String kind;
    @Column(name = "code_hash", nullable = false, length = 64)   private String codeHash;
    @Column(name = "last_four", nullable = false, length = 4)    private String lastFour;
    @Column(name = "face_value", nullable = false, precision = 15, scale = 2) private BigDecimal faceValue;
    @Column(name = "customer_id")                                private UUID customerId;
    @Column(name = "source_sale_id")                             private UUID sourceSaleId;
    @Column(name = "source_refund_id")                           private UUID sourceRefundId;
    @Column(name = "expires_at")                                 private Instant expiresAt;
    @Column(name = "issued_by")                                  private UUID issuedBy;
    @Column(name = "issued_by_name")                             private String issuedByName;
    @Column(name = "issued_at", nullable = false)                private Instant issuedAt;

    // Changed only by guarded queries, never by a save of this entity.
    @Column(nullable = false, length = 10, insertable = false, updatable = false) private String status;
    @Column(nullable = false, precision = 15, scale = 2, insertable = false, updatable = false) private BigDecimal balance;
    @Column(name = "activated_at", insertable = false, updatable = false)   private Instant activatedAt;
    @Column(name = "cancelled_by", insertable = false, updatable = false)   private UUID cancelledBy;
    @Column(name = "cancelled_at", insertable = false, updatable = false)   private Instant cancelledAt;
    @Column(name = "cancel_reason", insertable = false, updatable = false)  private String cancelReason;
    @Column(name = "failed_lookups", nullable = false, insertable = false, updatable = false) private int failedLookups;
    @Column(name = "locked_until", insertable = false, updatable = false)   private Instant lockedUntil;

    /** A new card, PENDING with a zero balance; the ISSUE entry and activation are applied by the service (G3). */
    public static PosCard create(TenantId tenantId, String kind, String codeHash, String lastFour, BigDecimal faceValue, UUID customerId,
                                 UUID sourceSaleId, UUID sourceRefundId, Instant expiresAt, UUID issuedBy, String issuedByName) {
        PosCard c = new PosCard();
        c.tenantId = tenantId; c.kind = kind; c.codeHash = codeHash; c.lastFour = lastFour; c.faceValue = faceValue;
        c.customerId = customerId; c.sourceSaleId = sourceSaleId; c.sourceRefundId = sourceRefundId; c.expiresAt = expiresAt;
        c.issuedBy = issuedBy; c.issuedByName = issuedByName; c.issuedAt = Instant.now();
        return c;
    }
}
