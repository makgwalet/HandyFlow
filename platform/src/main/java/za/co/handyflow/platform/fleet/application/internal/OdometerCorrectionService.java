package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.OdometerCorrection;
import za.co.handyflow.platform.fleet.domain.model.OdometerCorrectionRules;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.OdometerCorrectionRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.OdometerCorrectionRequest;
import za.co.handyflow.platform.fleet.dto.OdometerCorrectionResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Fixes a wrong odometer (typo, cluster replacement) in a way that is recorded and attributable. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OdometerCorrectionService {

    private final VehicleRepository vehicleRepository;
    private final OdometerCorrectionRepository correctionRepository;

    @Transactional
    public OdometerCorrectionResponse correct(TenantId tenantId, UUID vehicleId, UUID byUser, OdometerCorrectionRequest req) {
        Vehicle vehicle = vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
        int previous = vehicle.getCurrentOdometer();
        String problem = OdometerCorrectionRules.problem(previous, req.odometer(), req.reason());
        if (problem != null) throw new IllegalArgumentException(problem);

        vehicle.correctOdometer(req.odometer());
        vehicleRepository.save(vehicle);
        OdometerCorrection c = correctionRepository.save(
                OdometerCorrection.record(tenantId, vehicleId, previous, req.odometer(), req.reason(), byUser));
        log.info("Odometer corrected vehicle={} {} -> {} by={}", vehicleId, previous, req.odometer(), byUser);
        return toResponse(c);
    }

    @Transactional(readOnly = true)
    public List<OdometerCorrectionResponse> history(TenantId tenantId, UUID vehicleId) {
        vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
        return correctionRepository.findByVehicle(tenantId, vehicleId).stream().map(this::toResponse).toList();
    }

    private OdometerCorrectionResponse toResponse(OdometerCorrection c) {
        return new OdometerCorrectionResponse(c.getId(), c.getVehicleId(), c.getPreviousOdometer(), c.getCorrectedOdometer(),
                c.getReason(), c.getCorrectedBy(), c.getCorrectedAt());
    }
}
