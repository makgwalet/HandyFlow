package za.co.handyflow.platform.insurance.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One line in a policy's history: who changed what, and when. Never edited or deleted. */
@Entity
@Table(name = "ins_policy_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InsPolicyEvent {
    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @Column(nullable = false, length = 500)
    private String summary;

    @Column(name = "old_value", length = 500)
    private String oldValue;

    @Column(name = "new_value", length = 500)
    private String newValue;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "actor_name", length = 200)
    private String actorName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public static InsPolicyEvent of(TenantId tenantId, UUID policyId, String type, String summary, String oldValue, String newValue, UUID actorId, String actorName) {
        InsPolicyEvent e = new InsPolicyEvent();
        e.tenantId = tenantId;
        e.policyId = policyId;
        e.eventType = type;
        e.summary = cut(summary, 500);
        e.oldValue = cut(oldValue, 500);
        e.newValue = cut(newValue, 500);
        e.actorId = actorId;
        e.actorName = cut(actorName, 200);
        return e;
    }

    private static String cut(String s, int n) { return s == null ? null : (s.length() <= n ? s : s.substring(0, n)); }
}
