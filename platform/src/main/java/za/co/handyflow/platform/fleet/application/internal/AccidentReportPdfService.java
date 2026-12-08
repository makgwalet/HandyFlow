package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Accident;
import za.co.handyflow.platform.fleet.domain.model.AccidentEvidence;
import za.co.handyflow.platform.fleet.domain.model.AccidentEvidenceType;
import za.co.handyflow.platform.fleet.domain.model.Driver;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.AccidentEvidenceRepository;
import za.co.handyflow.platform.fleet.domain.repository.AccidentRepository;
import za.co.handyflow.platform.fleet.domain.repository.DriverRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.domain.repository.WorkOrderRepository;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The accident report and claim pack PDF: incident, our vehicle and driver, other party, police, witnesses, repair,
 * insurance claim, declaration, evidence list and photographs. Layout: {@code documents/fleet-accident-report.html}.
 * Photos are read from the company's own storage; only PNG and JPEG are printed, at most {@value #MAX_PHOTOS}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccidentReportPdfService {

    static final int MAX_PHOTOS = 6;
    private static final long MAX_IMAGE_BYTES = 1_500_000;
    private static final Set<String> PRINTABLE = Set.of("image/png", "image/jpeg");
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final AccidentRepository accidentRepository;
    private final AccidentEvidenceRepository evidenceRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final WorkOrderRepository workOrderRepository;
    private final FleetUploadSupport uploads;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID accidentId) {
        Accident a = accidentRepository.findByTenantAndId(tenantId, accidentId)
                .orElseThrow(() -> new ResourceNotFoundException("Accident", accidentId.toString()));
        Vehicle v = vehicleRepository.findActiveById(tenantId, a.getVehicleId()).orElse(null);
        Driver d = a.getDriverId() == null ? null : driverRepository.findActiveById(tenantId, a.getDriverId()).orElse(null);

        List<AccidentEvidence> evidence = evidenceRepository.findActiveByAccident(tenantId, accidentId);
        List<AccidentReportModel.EvidenceRow> evidenceRows = evidence.stream().map(e -> new AccidentReportModel.EvidenceRow(
                e.getType().name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT), e.getFileName(),
                e.getDescription() == null ? "" : e.getDescription())).toList();
        List<AccidentReportModel.PhotoView> photos = new ArrayList<>();
        for (AccidentEvidence e : evidence) {
            if (photos.size() >= MAX_PHOTOS) break;
            if (e.getType() != AccidentEvidenceType.PHOTO || !PRINTABLE.contains(e.getContentType())
                    || e.getSizeBytes() > MAX_IMAGE_BYTES) continue;
            String uri = dataUri(e.getStorageKey(), e.getContentType());
            if (uri != null) photos.add(new AccidentReportModel.PhotoView(
                    e.getDescription() == null || e.getDescription().isBlank() ? e.getFileName() : e.getDescription(), uri));
        }
        List<String> workOrders = workOrderRepository.findByAccident(tenantId, accidentId).stream()
                .map(w -> w.getReferenceNumber()).toList();

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);

        AccidentReportModel.Input in = new AccidentReportModel.Input(
                brand.companyName(), a.getReferenceNumber(), a.getStatus().name(), a.getOccurredAt(), a.getLocation(),
                v == null ? null : v.getRegistration(), v == null ? null : v.getMake() + " " + v.getModel(),
                a.getDriverName(), d == null ? null : d.getLicenseCode(), d == null ? null : d.getLicenseExpiry(),
                d == null ? null : d.getLicenseNumber(),
                a.getWeather() == null ? null : a.getWeather().name(), a.getRoadCondition() == null ? null : a.getRoadCondition().name(),
                a.isVehicleDrivable(), a.getInjuriesCount(), a.getFatalitiesCount(),
                a.getDescription(), a.getWitnesses(),
                a.getOtherVehicleRegistration(), a.getOtherDriverName(), a.getOtherDriverContact(), a.getOtherInsurer(), a.getThirdPartyDamage(),
                a.getSapsStation(), a.getPoliceCaseNumber(), a.getPoliceReference(),
                a.getEstimatedDamage(), a.getRepairer(), a.getRepairCost(), a.getReturnedToServiceAt(), workOrders,
                a.getClaimStatus().name(), a.getClaimInsurer(), a.getClaimNumber(), a.getClaimExcess(), a.getAssessorName(),
                a.getAssessmentDate(), a.getClaimSubmittedAt(), a.getClaimSettlementAmount(), a.getClaimSettledAt(), a.getResolutionNote(),
                evidenceRows, photos);

        AccidentReportModel doc = AccidentReportModel.of(in, ZonedDateTime.now(SAST));
        return renderer.pdf("fleet-accident-report", Map.of("doc", doc, "brand", brand));
    }

    private String dataUri(String key, String contentType) {
        try (InputStream in = uploads.open(key)) {
            return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        } catch (Exception e) {
            log.warn("[FLEET] Accident report: could not read image key={}", key);
            return null;
        }
    }
}
