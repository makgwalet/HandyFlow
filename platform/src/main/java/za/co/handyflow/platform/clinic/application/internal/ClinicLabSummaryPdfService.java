package za.co.handyflow.platform.clinic.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.clinic.domain.model.ClinicLabResult;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.repository.ClinicLabResultRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPatientRepository;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * FIX: "no lab result summary PDF" gap — distinct from the raw uploaded lab
 * PDF (a static file, download-only), this renders the *parsed/interpreted*
 * data as a clean formatted document for the patient's own records.
 * <p>
 * ClinicLabResult.parsedMarkersJson is a real jsonb column, but nothing in
 * this codebase currently populates it — no OCR/parsing pipeline exists yet
 * (confirmed in an earlier audit of this module). This gracefully degrades
 * when it's empty: shows the interpretation and lab metadata, and says
 * plainly that no structured marker data is available, rather than
 * rendering a broken or misleadingly-empty table.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicLabSummaryPdfService {

    private final ClinicLabResultRepository labResultRepo;
    private final ClinicPatientRepository patientRepo;
    private final TenantFacade tenantFacade;
    private final ObjectMapper objectMapper;
    private final DocumentRenderer printer;

    public byte[] generate(TenantId tenantId, UUID resultId) {
        ClinicLabResult result = labResultRepo.findByIdAndTenant(tenantId, resultId)
                .orElseThrow(() -> new ResourceNotFoundException("LabResult", resultId.toString()));

        ClinicPatient patient = result.getPatientId() != null
                ? patientRepo.findActiveById(tenantId, result.getPatientId()).orElse(null)
                : null;
        String companyName = tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()).orElse("");

        List<Map<String, Object>> markers = parseMarkers(result.getParsedMarkersJson(), resultId);

        return printer.pdf(RecordDocument.TEMPLATE, ClinicRecordPages.labSummary(ClinicRecordPages.brand(tenantFacade.findTenantDetails(tenantId).orElse(null), tenantFacade.findBrandColor(tenantId).orElse(null)), companyName, result, patient, markers).model());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseMarkers(String json, UUID resultId) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, List.class);
        } catch (Exception e) {
            log.warn("Could not parse markers JSON for lab result={}: {}", resultId, e.getMessage());
            return List.of();
        }
    }
}
