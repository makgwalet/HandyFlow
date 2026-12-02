package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One call, email, meeting or note with a client. Kept as a plain history: it is added to, not edited. */
@Entity
@Table(name = "reca_client_interactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyClientInteraction {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "contact_id")
    private UUID contactId;

    @Column(name = "kind", nullable = false)
    private String kind; // CALL | EMAIL | MEETING | NOTE | OTHER

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "follow_up_on")
    private LocalDate followUpOn;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RecAgencyClientInteraction create(UUID tenantId, UUID clientId, UUID contactId, String kind,
                                                    String summary, Instant occurredAt, LocalDate followUpOn,
                                                    UUID createdBy, String createdByName) {
        RecAgencyClientInteraction i = new RecAgencyClientInteraction();
        i.tenantId = tenantId;
        i.clientId = clientId;
        i.contactId = contactId;
        i.kind = kind;
        i.summary = summary.trim();
        i.occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        i.followUpOn = followUpOn;
        i.createdBy = createdBy;
        i.createdByName = createdByName;
        i.createdAt = Instant.now();
        return i;
    }
}
