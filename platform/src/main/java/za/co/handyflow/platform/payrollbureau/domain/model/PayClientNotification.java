package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** Record that one person was sent one notice, so it is never sent twice. */
@Entity
@Table(name = "pay_client_notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayClientNotification {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "event_type", nullable = false) private String eventType;
    @Column(name = "ref_key", nullable = false) private String refKey;
    @Column(name = "recipient_email", nullable = false) private String recipientEmail;
    @Column(name = "sent_at", nullable = false) private Instant sentAt = Instant.now();

    public static PayClientNotification of(UUID tenantId, UUID clientId, String eventType, String refKey, String email) {
        PayClientNotification n = new PayClientNotification();
        n.tenantId = tenantId; n.payClientId = clientId; n.eventType = eventType; n.refKey = refKey; n.recipientEmail = email;
        return n;
    }
}
