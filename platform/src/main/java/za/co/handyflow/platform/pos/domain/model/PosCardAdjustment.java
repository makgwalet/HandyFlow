package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A request to change a gift card's balance by hand (G7). It does nothing until a different person approves it. */
@Entity
@Table(name = "pos_card_adjustments")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosCardAdjustment {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "card_id", nullable = false)                       private UUID cardId;
    @Column(name = "change_amount", nullable = false, precision = 15, scale = 2) private BigDecimal change;
    @Column(nullable = false, length = 200)                           private String reason;
    @Column(nullable = false, length = 10)                            private String status = "PENDING";
    @Column(name = "requested_by", nullable = false)                  private UUID requestedBy;
    @Column(name = "requested_by_name")                               private String requestedByName;
    @Column(name = "requested_at", nullable = false)                  private Instant requestedAt = Instant.now();
    @Column(name = "decided_by")                                      private UUID decidedBy;
    @Column(name = "decided_by_name")                                 private String decidedByName;
    @Column(name = "decided_at")                                      private Instant decidedAt;
    @Column(name = "decision_note", length = 200)                     private String decisionNote;

    public static PosCardAdjustment request(TenantId tenantId, UUID cardId, BigDecimal change, String reason, UUID by, String byName) {
        PosCardAdjustment a = new PosCardAdjustment();
        a.tenantId = tenantId; a.cardId = cardId; a.change = change; a.reason = reason; a.requestedBy = by; a.requestedByName = byName;
        return a;
    }

    public void decide(String newStatus, UUID by, String byName, String note) {
        this.status = newStatus; this.decidedBy = by; this.decidedByName = byName; this.decidedAt = Instant.now(); this.decisionNote = note;
    }
}
