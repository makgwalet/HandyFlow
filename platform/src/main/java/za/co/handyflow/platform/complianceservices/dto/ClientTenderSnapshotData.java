package za.co.handyflow.platform.complianceservices.dto;

import za.co.handyflow.platform.businessreadiness.ReadinessAssessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * {@code pricing} is the price schedule exactly as it stood at submission: null for a tender never priced, and for snapshots taken before pricing existed.
 * The frozen shape captured into ClientTenderSubmissionSnapshot.snapshotJson.
 * Now includes a personnel section — added once the personnel-reference
 * design question was resolved (see ClientTenderPersonnel's own
 * Javadoc), following that decision rather than anticipating it.
 */
public record ClientTenderSnapshotData(
        UUID clientTenderId, UUID clientId, String tenderNumber, String name, String tenderAuthority,
        String authorityReferenceNumber, LocalDate closingDate, BigDecimal estimatedValue,
        String industry, String requiredClassOfWork, String status,
        List<RequirementSnapshot> requirements, List<PersonnelSnapshot> personnel, Instant capturedAt,
        ReadinessAssessment readiness,
        ClientTenderPricingResponse pricing,
        /** Why the tender was submitted with open requirements; null when nothing was open. */
        String submissionOverrideReason
) {
    /** Snapshots taken without an override reason, and ones stored before the field existed. */
    public ClientTenderSnapshotData(UUID clientTenderId, UUID clientId, String tenderNumber, String name, String tenderAuthority,
            String authorityReferenceNumber, LocalDate closingDate, BigDecimal estimatedValue, String industry, String requiredClassOfWork, String status,
            List<RequirementSnapshot> requirements, List<PersonnelSnapshot> personnel, Instant capturedAt, ReadinessAssessment readiness,
            ClientTenderPricingResponse pricing) {
        this(clientTenderId, clientId, tenderNumber, name, tenderAuthority, authorityReferenceNumber, closingDate, estimatedValue, industry,
                requiredClassOfWork, status, requirements, personnel, capturedAt, readiness, pricing, null);
    }

    /** The same record with the price schedule left out, for people who may read client tenders but not their pricing. */
    public ClientTenderSnapshotData withoutPricing() {
        return new ClientTenderSnapshotData(clientTenderId, clientId, tenderNumber, name, tenderAuthority, authorityReferenceNumber, closingDate, estimatedValue, industry,
                requiredClassOfWork, status, requirements, personnel, capturedAt, readiness, null, submissionOverrideReason);
    }

    /** The flags are null in snapshots stored before they existed. */
    public record RequirementSnapshot(String description, String source, String status, Boolean mandatory, Boolean disqualifying) {
        public RequirementSnapshot(String description, String source, String status) { this(description, source, status, null, null); }
    }

    /**
     * employeeFullName/employeeNumber are baked in here, unlike
     * ClientTenderPersonnelResponse's own live-looked-up fields — the
     * one deliberate exception to reference-not-copy in this part of the
     * module, same reasoning as compliancetender.TenderSnapshotData's
     * own PersonnelSnapshot: the whole point of a snapshot is that it
     * stays true even after the live HR record changes.
     */
    public record PersonnelSnapshot(UUID employeeId, String role, String employeeFullName, String employeeNumber) {}
}
