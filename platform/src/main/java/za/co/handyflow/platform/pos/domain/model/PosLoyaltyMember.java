package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/**
 * A loyalty member (L1): one per customer. The points balance is a cache of the points entries (L2) and is not writable from the entity: it changes
 * only with an entry, through a guarded query.
 */
@Entity
@Table(name = "pos_loyalty_members")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosLoyaltyMember {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "customer_id", nullable = false)  private UUID customerId;
    @Column(nullable = false, length = 10)           private String status = "ACTIVE";
    @Column(name = "points_balance", nullable = false, insertable = false, updatable = false) private long pointsBalance;
    @Column(name = "consent_id", nullable = false)   private UUID consentId;
    @Column(name = "enrolled_at", nullable = false)  private Instant enrolledAt = Instant.now();
    @Column(name = "enrolled_by")                    private UUID enrolledBy;
    @Column(name = "withdrawn_at")                   private Instant withdrawnAt;
    @Column(name = "withdrawn_by")                   private UUID withdrawnBy;
    @Column(name = "withdraw_reason", length = 200)  private String withdrawReason;

    public static PosLoyaltyMember enrol(TenantId tenantId, UUID customerId, UUID consentId, UUID by) {
        PosLoyaltyMember m = new PosLoyaltyMember();
        m.tenantId = tenantId; m.customerId = customerId; m.consentId = consentId; m.enrolledBy = by;
        return m;
    }

    /** A returning member: active again on a fresh consent. Earlier points stay as they were. */
    public void reactivate(UUID consentId, UUID by) {
        this.status = "ACTIVE"; this.consentId = consentId; this.enrolledAt = Instant.now(); this.enrolledBy = by;
        this.withdrawnAt = null; this.withdrawnBy = null; this.withdrawReason = null;
    }

    public void withdraw(UUID by, String reason) {
        this.status = "WITHDRAWN"; this.withdrawnAt = Instant.now(); this.withdrawnBy = by; this.withdrawReason = reason;
    }

    public boolean isActive() { return "ACTIVE".equals(status); }
}
