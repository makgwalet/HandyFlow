package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.clinic.domain.model.ClinicClaim;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.model.ClinicPractitioner;
import za.co.handyflow.platform.clinic.domain.repository.ClinicClaimRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPatientRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPractitionerRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/**
 * FIX: "no patient invoice/receipt PDF" gap — ClinicClaim already tracks
 * patientPortion separately from schemePortion, but there was no printable
 * document for the self-pay/co-pay amount after a claim. What it says stands in {@link ClinicRecordPages}.
 */
@Service
@RequiredArgsConstructor
public class ClinicPatientInvoicePdfService {

    private final ClinicClaimRepository claimRepo;
    private final ClinicPatientRepository patientRepo;
    private final ClinicPractitionerRepository practitionerRepo;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer printer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID claimId) {
        ClinicClaim claim = claimRepo.findActiveById(tenantId, claimId)
                .orElseThrow(() -> new ResourceNotFoundException("Claim", claimId.toString()));
        ClinicPatient patient = patientRepo.findActiveById(tenantId, claim.getPatientId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient", claim.getPatientId().toString()));
        ClinicPractitioner practitioner = claim.getPractitionerId() != null
                ? practitionerRepo.findActiveById(tenantId, claim.getPractitionerId()).orElse(null)
                : null;
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        return printer.pdf(RecordDocument.TEMPLATE, ClinicRecordPages.invoice(ClinicRecordPages.brand(tenant, tenantFacade.findBrandColor(tenantId).orElse(null)), tenant.companyName(), claim, patient, practitioner, LocalDate.now()).model());
    }
}
