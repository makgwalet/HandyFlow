package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.clinic.domain.model.ClinicClaim;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.repository.ClinicClaimRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPatientRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * The patient's credit note as a one-page PDF (patch 1009). Practice name, number, date, patient, the visit and the amount credited.
 * It says nothing about tax or the law, and the reason given when it was issued is internal and is not printed.
 */
@Service
@RequiredArgsConstructor
public class ClinicCreditNotePdfService {

    private final ClinicCreditNoteService creditNotes;
    private final ClinicClaimRepository claimRepo;
    private final ClinicPatientRepository patientRepo;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer printer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID patientId, UUID creditNoteId) {
        ClinicCreditNoteService.CreditNote note = creditNotes.get(tenantId, creditNoteId);
        // The address names the patient, so a note of another patient is "not found" and the read is logged against the right patient.
        if (!note.patientId().equals(patientId)) throw new ResourceNotFoundException("Credit note", creditNoteId.toString());
        ClinicPatient patient = patientRepo.findActiveById(tenantId, note.patientId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient", note.patientId().toString()));
        ClinicClaim claim = claimRepo.findActiveById(tenantId, note.claimId())
                .orElseThrow(() -> new ResourceNotFoundException("Visit", note.claimId().toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));
        return printer.pdf(RecordDocument.TEMPLATE, ClinicRecordPages.creditNote(ClinicRecordPages.brand(tenant, tenantFacade.findBrandColor(tenantId).orElse(null)), tenant.companyName(), note, patient, claim).model());
    }
}
