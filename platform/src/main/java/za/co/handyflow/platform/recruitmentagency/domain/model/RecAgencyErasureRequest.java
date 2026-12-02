package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A candidate's request to have their details erased, and what the agency decided. */
@Entity
@Table(name = "reca_candidate_erasure_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyErasureRequest {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "status", nullable = false)
    private String status = RecAgencyErasureRules.PENDING;

    @Column(name = "requested_by")
    private UUID requestedBy;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_by_name")
    private String decidedByName;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

    public static RecAgencyErasureRequest request(UUID tenantId, UUID candidateId, UUID requestedBy, String reason) {
        RecAgencyErasureRequest r = new RecAgencyErasureRequest();
        r.tenantId = tenantId;
        r.candidateId = candidateId;
        r.requestedBy = requestedBy;
        r.reason = reason;
        r.requestedAt = Instant.now();
        return r;
    }

    public void complete(UUID by, String byName, String note) {
        decide(RecAgencyErasureRules.COMPLETED, by, byName, note);
    }

    public void refuse(UUID by, String byName, String note) {
        decide(RecAgencyErasureRules.REFUSED, by, byName, note);
    }

    private void decide(String status, UUID by, String byName, String note) {
        this.status = status;
        this.decidedBy = by;
        this.decidedByName = byName;
        this.decidedAt = Instant.now();
        this.decisionNote = note;
    }
}
