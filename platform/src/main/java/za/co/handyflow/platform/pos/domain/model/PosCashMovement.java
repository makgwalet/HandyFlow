package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Cash leaving or entering a drawer inside an open session (phase 2B). Inserted, never edited; a mistake is put right by a new row. */
@Entity
@Table(name = "pos_cash_movements")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosCashMovement {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "session_id", nullable = false)    private UUID sessionId;
    @Column(name = "till_id")                         private UUID tillId;
    @Column(name = "movement_type", nullable = false, length = 10) private String movementType;
    @Column(nullable = false, precision = 15, scale = 2)           private BigDecimal amount;
    @Column(length = 200)                             private String reason;
    @Column(name = "client_key", length = 64)         private String clientKey;
    @Column(name = "created_by")                      private UUID createdBy;
    @Column(name = "created_by_name")                 private String createdByName;
    @Column(name = "created_at", nullable = false)    private Instant createdAt;

    public static PosCashMovement create(TenantId tenantId, UUID sessionId, UUID tillId, String type, BigDecimal amount,
                                         String reason, String clientKey, UUID createdBy, String createdByName) {
        PosCashMovement m = new PosCashMovement();
        m.tenantId = tenantId; m.sessionId = sessionId; m.tillId = tillId; m.movementType = type; m.amount = amount;
        m.reason = reason; m.clientKey = clientKey; m.createdBy = createdBy; m.createdByName = createdByName;
        m.createdAt = Instant.now();
        return m;
    }
}
