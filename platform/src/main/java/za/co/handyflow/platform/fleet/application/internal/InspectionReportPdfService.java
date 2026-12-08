package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.FleetIssue;
import za.co.handyflow.platform.fleet.domain.model.Inspection;
import za.co.handyflow.platform.fleet.domain.model.InspectionPhoto;
import za.co.handyflow.platform.fleet.domain.model.InspectionResult;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.DriverRepository;
import za.co.handyflow.platform.fleet.domain.repository.FleetIssueRepository;
import za.co.handyflow.platform.fleet.domain.repository.InspectionPhotoRepository;
import za.co.handyflow.platform.fleet.domain.repository.InspectionRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.io.InputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The vehicle inspection report PDF: result, defects found, checklist by section, remarks, sign-off and photographs.
 * Layout: {@code documents/fleet-inspection-report.html}. Photos and the signature are read from the company's own
 * storage and embedded; only PNG and JPEG are printed (the PDF engine cannot draw WebP), at most {@value #MAX_PHOTOS}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InspectionReportPdfService {

    static final int MAX_PHOTOS = 6;
    private static final long MAX_IMAGE_BYTES = 1_500_000;
    private static final Set<String> PRINTABLE = Set.of("image/png", "image/jpeg");
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final InspectionRepository inspectionRepository;
    private final InspectionPhotoRepository photoRepository;
    private final FleetIssueRepository issueRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final FleetUploadSupport uploads;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID inspectionId) {
        Inspection ins = inspectionRepository.findByTenantAndId(tenantId, inspectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Inspection", inspectionId.toString()));
        Vehicle v = vehicleRepository.findActiveById(tenantId, ins.getVehicleId()).orElse(null);

        List<InspectionReportModel.Item> items = ins.getResults().stream()
                .sorted(java.util.Comparator.comparingInt(InspectionResult::getSortOrder))
                .map(r -> new InspectionReportModel.Item(r.getSection(), r.getLabel(),
                        r.getSeverity() == null ? null : r.getSeverity().name(),
                        r.getOutcome() == null ? null : r.getOutcome().name(), r.getComment())).toList();

        Map<UUID, String> labelByResult = new HashMap<>();
        ins.getResults().forEach(r -> labelByResult.put(r.getId(), (r.getSection() == null ? "" : r.getSection() + " — ") + r.getLabel()));
        List<InspectionReportModel.Defect> defects = new ArrayList<>();
        for (FleetIssue i : issueRepository.findBySourceInspection(tenantId, inspectionId)) {
            defects.add(new InspectionReportModel.Defect("DEF-" + i.getId().toString().substring(0, 6).toUpperCase(),
                    i.getTitle(), i.getSeverity().name(), i.getDescription(),
                    i.getSourceResultId() == null ? null : labelByResult.get(i.getSourceResultId())));
        }

        String driver = ins.getDriverId() == null ? null : driverRepository.findActiveById(tenantId, ins.getDriverId())
                .map(d -> d.getFirstName() + " " + d.getLastName()).orElse(null);

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);

        InspectionReportModel.Input in = new InspectionReportModel.Input(
                brand.companyName(), ins.getId().toString(), ins.getTemplateName(),
                ins.getInspectionType() == null ? null : ins.getInspectionType().name(),
                ins.getVerdict() == null ? null : ins.getVerdict().name(), ins.getStatus().name(),
                ins.getStartedAt(), ins.getCompletedAt(), ins.getOdometer(), ins.getInspectorName(), driver,
                v == null ? null : v.getRegistration(), v == null ? null : v.getMake() + " " + v.getModel(),
                v == null ? null : v.getVin(), v == null ? null : v.getLicenceDiscExpiry(),
                items, defects, ins.getNotes(), ins.getSignerName(), ins.getSignedAt(),
                signatureImage(ins), photos(tenantId, inspectionId));

        InspectionReportModel doc = InspectionReportModel.of(in, ZonedDateTime.now(SAST));
        return renderer.pdf("fleet-inspection-report", Map.of("doc", doc, "brand", brand));
    }

    private String signatureImage(Inspection ins) {
        if (ins.getSignatureKey() == null || !PRINTABLE.contains(ins.getSignatureContentType())) return null;
        return dataUri(ins.getSignatureKey(), ins.getSignatureContentType());
    }

    private List<InspectionReportModel.PhotoView> photos(TenantId tenantId, UUID inspectionId) {
        List<InspectionReportModel.PhotoView> out = new ArrayList<>();
        for (InspectionPhoto p : photoRepository.findByInspection(tenantId, inspectionId)) {
            if (out.size() >= MAX_PHOTOS) break;
            if (!PRINTABLE.contains(p.getContentType()) || p.getSizeBytes() > MAX_IMAGE_BYTES) continue;
            String uri = dataUri(p.getStorageKey(), p.getContentType());
            if (uri != null) out.add(new InspectionReportModel.PhotoView(p.getCaption() == null ? p.getFileName() : p.getCaption(), uri));
        }
        return out;
    }

    /** A data URI for a stored image, or null if it cannot be read (the report is still printed without it). */
    private String dataUri(String key, String contentType) {
        try (InputStream in = uploads.open(key)) {
            return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        } catch (Exception e) {
            log.warn("[FLEET] Inspection report: could not read image key={}", key);
            return null;
        }
    }
}
