package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One assessment of a candidate: what, when, by whom, the result and any score, and the result file. Edited if it was wrong, never removed (only erasure removes it). */
@Entity
@Table(name = "reca_assessments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyAssessment {

    @Id
    private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "candidate_id", nullable = false) private UUID candidateId;
    @Column(name = "requisition_id") private UUID requisitionId;
    @Column(name = "kind", nullable = false) private String kind;
    @Column(name = "title", nullable = false) private String title;
    @Column(name = "provider") private String provider;
    @Column(name = "assessed_on", nullable = false) private LocalDate assessedOn;
    @Column(name = "status", nullable = false) private String status;
    @Column(name = "result") private String result;
    @Column(name = "score") private BigDecimal score;
    @Column(name = "max_score") private BigDecimal maxScore;
    @Column(name = "notes", columnDefinition = "TEXT") private String notes;
    @Column(name = "file_evidence_id") private UUID fileEvidenceId;
    @Column(name = "file_name") private String fileName;
    @Column(name = "recorded_by") private UUID recordedBy;
    @Column(name = "recorded_by_name") private String recordedByName;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    public static RecAgencyAssessment record(UUID tenantId, UUID candidateId, UUID requisitionId, RecAgencyAssessmentRules.Clean c,
                                             UUID by, String byName) {
        RecAgencyAssessment a = new RecAgencyAssessment();
        a.tenantId = tenantId;
        a.candidateId = candidateId;
        a.requisitionId = requisitionId;
        a.recordedBy = by;
        a.recordedByName = byName;
        a.createdAt = Instant.now();
        a.apply(c);
        return a;
    }

    public void update(UUID requisitionId, RecAgencyAssessmentRules.Clean c) {
        this.requisitionId = requisitionId;
        apply(c);
    }

    private void apply(RecAgencyAssessmentRules.Clean c) {
        this.kind = c.kind();
        this.title = c.title();
        this.provider = c.provider();
        this.assessedOn = c.assessedOn();
        this.status = c.status();
        this.result = c.result();
        this.score = c.score();
        this.maxScore = c.maxScore();
        this.notes = c.notes();
        this.updatedAt = Instant.now();
    }

    public void attachFile(UUID evidenceId, String name) {
        this.fileEvidenceId = evidenceId;
        this.fileName = name;
        this.updatedAt = Instant.now();
    }

    /** Erasure: what was written about the person goes, with the file; the record stays so the role's history is whole. */
    public void clearPersonalDetails() {
        this.notes = null;
        this.provider = null;
        this.score = null;
        this.maxScore = null;
        this.result = null;
        this.title = "Erased";
        this.fileEvidenceId = null;
        this.fileName = null;
        this.updatedAt = Instant.now();
    }
}
