package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.AccidentRepository;
import za.co.handyflow.platform.fleet.domain.repository.OdometerCorrectionRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleLifecycleEventRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleServiceRepository;
import za.co.handyflow.platform.fleet.dto.VehicleCostSummaryResponse;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

/** The vehicle history report PDF. Layout: {@code documents/fleet-vehicle-history.html}. */
@Service
@RequiredArgsConstructor
public class VehicleHistoryPdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final int FETCH = 500;

    private final VehicleRepository vehicleRepository;
    private final VehicleServiceRepository serviceRepository;
    private final AccidentRepository accidentRepository;
    private final OdometerCorrectionRepository correctionRepository;
    private final VehicleLifecycleEventRepository lifecycleRepository;
    private final FleetCostService costService;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID vehicleId) {
        Vehicle v = vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
        VehicleCostSummaryResponse cost = costService.getCostSummary(tenantId, vehicleId);

        var services = serviceRepository.findByVehicle(vehicleId, PageRequest.of(0, FETCH)).getContent().stream()
                .map(s -> new VehicleHistoryModel.ServiceIn(s.getServiceDate(), s.getType(), s.getDescription(),
                        s.getOdometerAtService(), s.getSupplier(), s.getCost())).toList();
        var accidents = accidentRepository.findByVehicle(tenantId, vehicleId, PageRequest.of(0, FETCH)).getContent().stream()
                .map(a -> new VehicleHistoryModel.AccidentIn(a.getOccurredAt().atZone(SAST).toLocalDate(),
                        a.getReferenceNumber(), a.getLocation(), a.getStatus().name(), a.getRepairCost())).toList();
        var corrections = correctionRepository.findByVehicle(tenantId, vehicleId).stream()
                .map(c -> new VehicleHistoryModel.CorrectionIn(c.getCorrectedAt().atZone(SAST).toLocalDate(),
                        c.getPreviousOdometer(), c.getCorrectedOdometer(), c.getReason())).toList();
        var events = lifecycleRepository.findByVehicle(tenantId, vehicleId).stream()
                .map(e -> new VehicleHistoryModel.EventIn(e.getOccurredAt().atZone(SAST).toLocalDate(), e.getEventType().name(),
                        e.getFromStatus() == null ? null : e.getFromStatus().name(),
                        e.getToStatus() == null ? null : e.getToStatus().name(),
                        e.getNote() != null ? e.getNote() : e.getReason())).toList();

        var in = new VehicleHistoryModel.Input(v.getRegistration(), v.getMake(), v.getModel(), v.getYear(), v.getColour(),
                v.getVin(), v.getEngineNumber(), v.getVehicleType(), v.getFuelType(), v.getStatus().name(),
                v.getLifecycleStatus().name(), v.getCurrentOdometer() == null ? 0 : v.getCurrentOdometer(),
                v.getAcquisitionMethod() == null ? null : v.getAcquisitionMethod().name(),
                v.getPurchaseDate(), v.getPurchasePrice(), v.getCurrentBookValue(), v.getCurrentEstimatedValue(),
                services, accidents, corrections, events,
                cost.totalServiceCost(), cost.totalFuelCost(), cost.totalOtherCost(), cost.totalCost(),
                cost.totalKm(), cost.costPerKm());

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        VehicleHistoryModel doc = VehicleHistoryModel.of(brand.companyName(), in, ZonedDateTime.now(SAST));
        return renderer.pdf("fleet-vehicle-history", Map.of("doc", doc, "brand", brand));
    }
}
