package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A till allowed to sell offline. Registered by an administrator, revoked with a reason, never deleted. */
@Entity
@Table(name = "pos_offline_devices")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosOfflineDevice {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "client_device_id", nullable = false, length = 40) private String clientDeviceId;
    @Column(nullable = false, length = 8)                             private String code;
    @Column(nullable = false, length = 100)                           private String name;
    @Column(name = "till_id")                                         private UUID tillId;
    @Column(name = "registered_by")                                   private UUID registeredBy;
    @Column(name = "registered_at", nullable = false)                 private Instant registeredAt = Instant.now();
    @Column(name = "last_sync_at")                                    private Instant lastSyncAt;
    @Column(name = "revoked_at")                                      private Instant revokedAt;
    @Column(name = "revoked_by")                                      private UUID revokedBy;
    @Column(name = "revoked_reason", length = 200)                    private String revokedReason;

    public static PosOfflineDevice register(TenantId tenantId, String clientDeviceId, String code, String name, UUID tillId, UUID by) {
        PosOfflineDevice d = new PosOfflineDevice();
        d.tenantId = tenantId; d.clientDeviceId = clientDeviceId; d.code = code; d.name = name; d.tillId = tillId; d.registeredBy = by;
        return d;
    }

    public boolean isRevoked() { return revokedAt != null; }

    public void revoke(String reason, UUID by) { this.revokedAt = Instant.now(); this.revokedReason = reason; this.revokedBy = by; }
    public void touchSync(Instant at) { this.lastSyncAt = at; }
}
