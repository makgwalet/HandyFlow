package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One record of a candidate agreeing to something (keeping their details, or sending them to clients). Never edited: withdrawn instead. */
@Entity
@Table(name = "reca_candidate_consents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyCandidateConsent {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "purpose", nullable = false)
    private String purpose;

    @Column(name = "source", nullable = false)
    private String source;

    @Column(name = "statement_version", nullable = false)
    private String statementVersion;

    @Column(name = "statement_text", nullable = false, columnDefinition = "TEXT")
    private String statementText;

    @Column(name = "reference")
    private String reference;

    @Column(name = "granted_on", nullable = false)
    private LocalDate grantedOn;

    @Column(name = "expires_on", nullable = false)
    private LocalDate expiresOn;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    @Column(name = "withdrawn_by")
    private UUID withdrawnBy;

    @Column(name = "withdrawal_reason", columnDefinition = "TEXT")
    private String withdrawalReason;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_by_name")
    private String recordedByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RecAgencyCandidateConsent record(UUID tenantId, UUID candidateId, String purpose, String source, String reference,
                                                   LocalDate grantedOn, LocalDate expiresOn, UUID recordedBy, String recordedByName) {
        RecAgencyCandidateConsent c = new RecAgencyCandidateConsent();
        c.tenantId = tenantId;
        c.candidateId = candidateId;
        c.purpose = purpose;
        c.source = source;
        c.statementVersion = RecAgencyConsentRules.VERSION;
        c.statementText = RecAgencyConsentRules.STATEMENT;
        c.reference = reference;
        c.grantedOn = grantedOn;
        c.expiresOn = RecAgencyConsentRules.expiryFor(grantedOn, expiresOn);
        c.recordedBy = recordedBy;
        c.recordedByName = recordedByName;
        c.createdAt = Instant.now();
        return c;
    }

    public void withdraw(String reason, UUID by) {
        this.withdrawnAt = Instant.now();
        this.withdrawnBy = by;
        this.withdrawalReason = reason;
    }

    public boolean isValidOn(LocalDate today) {
        return withdrawnAt == null && !today.isBefore(grantedOn) && !today.isAfter(expiresOn);
    }
}
