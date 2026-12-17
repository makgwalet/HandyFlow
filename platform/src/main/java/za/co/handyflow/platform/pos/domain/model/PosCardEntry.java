package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One line in a card's ledger (G2). Inserted, never edited or deleted (a database trigger refuses both); a mistake is put right by a new entry. */
@Entity
@Table(name = "pos_card_entries")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosCardEntry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "card_id", nullable = false)                  private UUID cardId;
    @Column(name = "entry_type", nullable = false, length = 14)  private String entryType;
    @Column(nullable = false, precision = 15, scale = 2)         private BigDecimal amount;
    @Column(name = "reference_id")                               private UUID referenceId;
    @Column(length = 200)                                        private String reason;
    @Column(name = "created_by")                                 private UUID createdBy;
    @Column(name = "created_by_name")                            private String createdByName;
    @Column(name = "approved_by")                                private UUID approvedBy;
    @Column(name = "created_at", nullable = false)               private Instant createdAt;
    @Column(name = "idempotency_key", nullable = false, length = 120) private String idempotencyKey;

    public static PosCardEntry create(TenantId tenantId, UUID cardId, String type, BigDecimal amount, UUID referenceId, String reason,
                                      UUID createdBy, String createdByName, UUID approvedBy, String idempotencyKey) {
        PosCardEntry e = new PosCardEntry();
        e.tenantId = tenantId; e.cardId = cardId; e.entryType = type; e.amount = amount; e.referenceId = referenceId; e.reason = reason;
        e.createdBy = createdBy; e.createdByName = createdByName; e.approvedBy = approvedBy; e.idempotencyKey = idempotencyKey;
        e.createdAt = Instant.now();
        return e;
    }
}
