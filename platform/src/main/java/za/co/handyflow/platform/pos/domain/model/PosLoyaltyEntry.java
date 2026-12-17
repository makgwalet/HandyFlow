package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One line in a member's points ledger (L2). Inserted, never edited or deleted (a database trigger refuses both). */
@Entity
@Table(name = "pos_loyalty_entries")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosLoyaltyEntry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "member_id", nullable = false)                 private UUID memberId;
    @Column(name = "entry_type", nullable = false, length = 10)   private String entryType;
    @Column(nullable = false)                                     private long points;
    @Column(name = "reference_id")                                private UUID referenceId;
    @Column(length = 200)                                         private String reason;
    @Column(name = "created_by")                                  private UUID createdBy;
    @Column(name = "created_by_name")                             private String createdByName;
    @Column(name = "created_at", nullable = false)                private Instant createdAt = Instant.now();
    @Column(name = "idempotency_key", nullable = false, length = 120) private String idempotencyKey;

    public static PosLoyaltyEntry create(TenantId tenantId, UUID memberId, String type, long points, UUID referenceId, String reason,
                                         UUID createdBy, String createdByName, String idempotencyKey) {
        PosLoyaltyEntry e = new PosLoyaltyEntry();
        e.tenantId = tenantId; e.memberId = memberId; e.entryType = type; e.points = points; e.referenceId = referenceId; e.reason = reason;
        e.createdBy = createdBy; e.createdByName = createdByName; e.idempotencyKey = idempotencyKey;
        return e;
    }
}
