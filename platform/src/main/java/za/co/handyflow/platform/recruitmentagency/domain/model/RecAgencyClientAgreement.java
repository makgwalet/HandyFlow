package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A client's terms of business or mandate with the agency: fee, guarantee, payment terms, exclusivity, dates. */
@Entity
@Table(name = "reca_client_agreements")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyClientAgreement {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "agreement_type", nullable = false)
    private String agreementType;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "status", nullable = false)
    private String status = "DRAFT"; // DRAFT | ACTIVE | TERMINATED

    @Column(name = "fee_pct", precision = 5, scale = 2)
    private BigDecimal feePct;

    @Column(name = "guarantee_days")
    private Integer guaranteeDays;

    @Column(name = "payment_terms_days")
    private Integer paymentTermsDays;

    @Column(name = "is_exclusive", nullable = false)
    private boolean exclusiveMandate;

    @Column(name = "replacement_terms", columnDefinition = "TEXT")
    private String replacementTerms;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "signed_on")
    private LocalDate signedOn;

    @Column(name = "signed_by_name")
    private String signedByName;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "terminated_at")
    private Instant terminatedAt;

    @Column(name = "termination_reason", columnDefinition = "TEXT")
    private String terminationReason;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static RecAgencyClientAgreement create(UUID tenantId, UUID clientId, String type, String title, BigDecimal feePct,
                                                  Integer guaranteeDays, Integer paymentTermsDays, boolean exclusive,
                                                  String replacementTerms, LocalDate validFrom, LocalDate validTo,
                                                  LocalDate signedOn, String signedByName, String notes, UUID createdBy) {
        RecAgencyClientAgreement a = new RecAgencyClientAgreement();
        a.tenantId = tenantId;
        a.clientId = clientId;
        a.createdBy = createdBy;
        a.createdAt = Instant.now();
        a.apply(type, title, feePct, guaranteeDays, paymentTermsDays, exclusive, replacementTerms, validFrom, validTo, signedOn, signedByName, notes);
        return a;
    }

    /** Changes the details. The service checks the agreement is still a draft first. */
    public void update(String type, String title, BigDecimal feePct, Integer guaranteeDays, Integer paymentTermsDays, boolean exclusive,
                       String replacementTerms, LocalDate validFrom, LocalDate validTo, LocalDate signedOn, String signedByName, String notes) {
        apply(type, title, feePct, guaranteeDays, paymentTermsDays, exclusive, replacementTerms, validFrom, validTo, signedOn, signedByName, notes);
    }

    private void apply(String type, String title, BigDecimal feePct, Integer guaranteeDays, Integer paymentTermsDays, boolean exclusive,
                       String replacementTerms, LocalDate validFrom, LocalDate validTo, LocalDate signedOn, String signedByName, String notes) {
        this.agreementType = type;
        this.title = title.trim();
        this.feePct = feePct;
        this.guaranteeDays = guaranteeDays;
        this.paymentTermsDays = paymentTermsDays;
        this.exclusiveMandate = exclusive;
        this.replacementTerms = replacementTerms;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.signedOn = signedOn;
        this.signedByName = signedByName;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    public void activate() {
        this.status = "ACTIVE";
        this.updatedAt = Instant.now();
    }

    public void terminate(String reason) {
        this.status = "TERMINATED";
        this.terminatedAt = Instant.now();
        this.terminationReason = reason;
        this.updatedAt = Instant.now();
    }

    public boolean isInForce(LocalDate today) {
        return RecAgencyAgreementRules.inForce(status, validFrom, validTo, today);
    }

    /** The signed copy kept as evidence. */
    @Column(name = "signed_evidence_id")
    private UUID signedEvidenceId;

    @Column(name = "signed_file_name")
    private String signedFileName;

    public void attachSignedCopy(UUID evidenceId, String fileName) {
        this.signedEvidenceId = evidenceId;
        this.signedFileName = fileName;
        this.updatedAt = Instant.now();
    }
}
