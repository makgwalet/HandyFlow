package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One piece of feedback from a client about a candidate put forward to them. Kept as history: added to, never edited, so a change of mind is a new entry. */
@Entity
@Table(name = "reca_client_feedback")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyClientFeedback {

    @Id
    private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "placement_id", nullable = false) private UUID placementId;
    @Column(name = "candidate_id", nullable = false) private UUID candidateId;
    @Column(name = "requisition_id", nullable = false) private UUID requisitionId;
    @Column(name = "client_id", nullable = false) private UUID clientId;
    @Column(name = "interview_id") private UUID interviewId;
    @Column(name = "verdict", nullable = false) private String verdict;
    @JdbcTypeCode(SqlTypes.SMALLINT) @Column(name = "rating") private Integer rating;
    @Column(name = "comment") private String comment;
    @Column(name = "given_by_name", nullable = false) private String givenByName;
    @Column(name = "source", nullable = false) private String source;
    @Column(name = "recorded_by_name") private String recordedByName;
    @Column(name = "portal_user_id") private UUID portalUserId;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;

    public static RecAgencyClientFeedback record(RecAgencyPlacement placement, UUID interviewId, RecAgencyClientFeedbackRules.Clean c,
                                                 String source, String recordedByName, UUID portalUserId) {
        RecAgencyClientFeedback f = new RecAgencyClientFeedback();
        f.tenantId = placement.getTenantId();
        f.placementId = placement.getId();
        f.candidateId = placement.getCandidateId();
        f.requisitionId = placement.getRequisitionId();
        f.clientId = placement.getClientId();
        f.interviewId = interviewId;
        f.verdict = c.verdict();
        f.rating = c.rating();
        f.comment = c.comment();
        f.givenByName = c.givenBy();
        f.source = source;
        f.recordedByName = recordedByName;
        f.portalUserId = portalUserId;
        f.createdAt = Instant.now();
        return f;
    }

    /** Erasure: what was said about the person goes; the fact that the client answered, and when, stays. */
    public void clearPersonalDetails() {
        this.comment = null;
        this.rating = null;
    }
}
