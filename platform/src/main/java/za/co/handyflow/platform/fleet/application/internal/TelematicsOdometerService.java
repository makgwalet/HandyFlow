package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules.Decision;
import za.co.handyflow.platform.fleet.domain.model.TelematicsSettings;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.model.VehicleLastPosition;
import za.co.handyflow.platform.fleet.domain.repository.TelematicsSettingsRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleLastPositionRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.OdometerSyncDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The odometer-sync setting and the list of vehicles whose tracker reading is being ignored (see {@link TelematicsOdometerRules}). */
@Slf4j
@Service
@RequiredArgsConstructor
public class TelematicsOdometerService {

    private final TelematicsSettingsRepository settingsRepository;
    private final VehicleLastPositionRepository lastPositionRepository;
    private final VehicleRepository vehicleRepository;

    @Transactional(readOnly = true)
    public OdometerSyncDtos.Status status(TenantId tenantId) {
        TelematicsSettings s = settingsRepository.findByTenantId(tenantId).orElseGet(() -> TelematicsSettings.defaults(tenantId));
        List<OdometerSyncDtos.Mismatch> out = new ArrayList<>();
        List<VehicleLastPosition> positions = lastPositionRepository.findAllForTenant(tenantId).stream()
                .filter(p -> p.getOdometerKm() != null).toList();
        if (!positions.isEmpty()) {
            Map<UUID, Vehicle> vehicles = vehicleRepository.findAllById(positions.stream().map(VehicleLastPosition::getVehicleId).toList())
                    .stream().filter(v -> v.getDeletedAt() == null && tenantId.equals(v.getTenantId()))
                    .collect(Collectors.toMap(Vehicle::getId, Function.identity()));
            for (VehicleLastPosition p : positions) {
                Vehicle v = vehicles.get(p.getVehicleId());
                if (v == null) continue;
                int current = v.getCurrentOdometer() == null ? 0 : v.getCurrentOdometer();
                Decision d = TelematicsOdometerRules.decide(current, p.getOdometerKm(), s.getOdometerMaxJumpKm());
                String message = TelematicsOdometerRules.explain(d, current, p.getOdometerKm());
                if (message != null)
                    out.add(new OdometerSyncDtos.Mismatch(v.getId(), v.getRegistration(), current, (int) Math.floor(p.getOdometerKm()), d.outcome().name(), message));
            }
            out.sort((a, b) -> a.registration().compareToIgnoreCase(b.registration()));
        }
        return new OdometerSyncDtos.Status(s.isSyncOdometer(), s.getOdometerMaxJumpKm(), out);
    }

    @Transactional
    public OdometerSyncDtos.Status update(TenantId tenantId, UUID userId, OdometerSyncDtos.Update req) {
        TelematicsSettings s = settingsRepository.findByTenantId(tenantId).orElseGet(() -> TelematicsSettings.defaults(tenantId));
        s.applyOdometerSync(req.enabled(), req.maxJumpKm(), userId);
        settingsRepository.save(s);
        log.info("Tracker odometer sync enabled={} maxJump={} tenant={}", req.enabled(), req.maxJumpKm(), tenantId);
        return status(tenantId);
    }
}
