package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.clinic.domain.model.ClinicClaim;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.model.ClinicPractitioner;
import za.co.handyflow.platform.clinic.domain.repository.ClinicClaimRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPatientRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPractitionerRepository;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * FIX: "no claim submission form/EDI record" gap — a printable record of
 * exactly what was submitted to the scheme, useful for dispute resolution
 * when a scheme's own portal disagrees with what the practice actually
 * sent. Only meaningful for claims that have actually been submitted —
 * "what was submitted" has no answer for a DRAFT claim.
 */
@Service
@RequiredArgsConstructor
public class ClinicClaimSubmissionPdfService {

    private final ClinicClaimRepository claimRepo;
    private final ClinicPatientRepository patientRepo;
    private final ClinicPractitionerRepository practitionerRepo;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer printer;

    public byte[] generate(TenantId tenantId, UUID claimId) {
        ClinicClaim claim = claimRepo.findActiveById(tenantId, claimId)
                .orElseThrow(() -> new ResourceNotFoundException("Claim", claimId.toString()));

        if ("DRAFT".equals(claim.getStatus())) {
            throw new IllegalStateException(
                    "This claim hasn't been submitted yet — there's nothing to record");
        }

        ClinicPatient patient = patientRepo.findActiveById(tenantId, claim.getPatientId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient", claim.getPatientId().toString()));
        ClinicPractitioner practitioner = claim.getPractitionerId() != null
                ? practitionerRepo.findActiveById(tenantId, claim.getPractitionerId()).orElse(null)
                : null;
        String companyName = tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()).orElse("");

        return printer.pdf(RecordDocument.TEMPLATE, ClinicRecordPages.claimRecord(ClinicRecordPages.brand(tenantFacade.findTenantDetails(tenantId).orElse(null), tenantFacade.findBrandColor(tenantId).orElse(null)), companyName, claim, patient, practitioner).model());
    }
}
