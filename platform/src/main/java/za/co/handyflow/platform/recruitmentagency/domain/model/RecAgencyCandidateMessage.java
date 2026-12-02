package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A short note of one call, email or message to or from a candidate. Kept as history: added to, not edited. */
@Entity
@Table(name = "reca_candidate_messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyCandidateMessage {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "requisition_id")
    private UUID requisitionId;

    @Column(name = "channel", nullable = false)
    private String channel;

    @Column(name = "direction", nullable = false)
    private String direction;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RecAgencyCandidateMessage log(UUID tenantId, UUID candidateId, UUID requisitionId, String channel, String direction,
                                                String summary, Instant occurredAt, UUID createdBy, String createdByName) {
        if (summary == null || summary.isBlank()) throw new IllegalArgumentException("Say what was discussed");
        if (summary.trim().length() > 2000) throw new IllegalArgumentException("Keep the note under 2000 characters");
        RecAgencyCandidateMessage m = new RecAgencyCandidateMessage();
        m.tenantId = tenantId;
        m.candidateId = candidateId;
        m.requisitionId = requisitionId;
        m.channel = RecAgencyInterviewRules.checkChannel(channel);
        m.direction = RecAgencyInterviewRules.checkDirection(direction);
        m.summary = summary.trim();
        m.occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        m.createdBy = createdBy;
        m.createdByName = createdByName;
        m.createdAt = Instant.now();
        return m;
    }
}
