package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.fleet.domain.model.Driver;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.model.VehicleLifecycleStatus;
import za.co.handyflow.platform.fleet.domain.repository.*;
import za.co.handyflow.platform.fleet.dto.StartTripRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Trip start and driver assignment refuse unlicensed or out-of-date combinations (audit P0-4, E4). */
@ExtendWith(MockitoExtension.class)
class FleetServiceDispatchTest {
    static final TenantId TENANT = TenantId.of(UUID.randomUUID());

    @Mock VehicleRepository vehicleRepository;
    @Mock DriverRepository driverRepository;
    @Mock AccidentRepository accidentRepository;
    @Mock AssetProfileRepository assetProfileRepository;
    @Mock TripRepository tripRepository;
    @Mock FleetIssueRepository issueRepository;
    @InjectMocks FleetService service;

    private Vehicle vehicle(LocalDate disc, LocalDate roadworthy, Integer gvm) {
        Vehicle v = mock(Vehicle.class);
        lenient().when(v.getId()).thenReturn(UUID.randomUUID());
        lenient().when(v.getRegistration()).thenReturn("JK 17 LP GP");
        lenient().when(v.getLifecycleStatus()).thenReturn(VehicleLifecycleStatus.ACTIVE);
        lenient().when(v.getLicenceDiscExpiry()).thenReturn(disc);
        lenient().when(v.getRoadworthyExpiry()).thenReturn(roadworthy);
        lenient().when(v.getGvmKg()).thenReturn(gvm);
        return v;
    }

    private StartTripRequest start(UUID driverId) {
        return new StartTripRequest(null, "x", "run", "BUSINESS", "depot", 1000, Instant.now(), driverId);
    }

    @Test
    void expiredRoadworthyStopsTheTrip() {
        Vehicle v = vehicle(LocalDate.now().plusDays(100), LocalDate.now().minusDays(17), 3210);
        UUID id = UUID.randomUUID();
        when(vehicleRepository.findActiveById(TENANT, id)).thenReturn(Optional.of(v));
        when(accidentRepository.findUndrivableOpen(TENANT, id)).thenReturn(List.of());
        assertThatThrownBy(() -> service.startTrip(TENANT, id, start(null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("roadworthy certificate expired");
    }

    @Test
    void openSafetyDefectStopsTheTrip() {
        Vehicle v = vehicle(LocalDate.now().plusDays(100), LocalDate.now().plusDays(100), 3210);
        UUID id = UUID.randomUUID();
        when(vehicleRepository.findActiveById(TENANT, id)).thenReturn(Optional.of(v));
        when(accidentRepository.findUndrivableOpen(TENANT, id)).thenReturn(List.of());
        when(issueRepository.findOpenBySeverity(any(), any(), any(), any())).thenReturn(List.of(
                za.co.handyflow.platform.fleet.domain.model.FleetIssue.manual(TENANT, id, "Brakes — service brake",
                        null, za.co.handyflow.platform.fleet.domain.model.IssueSeverity.CRITICAL, null)));
        assertThatThrownBy(() -> service.startTrip(TENANT, id, start(null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("open safety defect");
    }

    @Test
    void codeBDriverCannotTakeAHeavyTruck() {
        Vehicle v = vehicle(LocalDate.now().plusDays(100), LocalDate.now().plusDays(100), 26_000);
        UUID id = UUID.randomUUID();
        Driver d = mock(Driver.class);
        UUID did = UUID.randomUUID();
        when(d.getStatus()).thenReturn("ACTIVE");
        when(d.getFullName()).thenReturn("Thabo Mokoena");
        when(d.getLicenseCode()).thenReturn("B");
        when(vehicleRepository.findActiveById(TENANT, id)).thenReturn(Optional.of(v));
        when(accidentRepository.findUndrivableOpen(TENANT, id)).thenReturn(List.of());
        when(driverRepository.findActiveById(TENANT, did)).thenReturn(Optional.of(d));
        when(assetProfileRepository.findCoupledTo(any(), any())).thenReturn(List.of());
        assertThatThrownBy(() -> service.startTrip(TENANT, id, start(did)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("does not cover this vehicle");
    }

    @Test
    void assignRefusesADriverFromAnotherCompany() {
        UUID id = UUID.randomUUID();
        UUID foreign = UUID.randomUUID();
        when(vehicleRepository.findActiveById(TENANT, id)).thenReturn(Optional.of(mock(Vehicle.class)));
        when(driverRepository.findActiveById(TENANT, foreign)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.assignDriver(TENANT, id, foreign)).isInstanceOf(ResourceNotFoundException.class);
    }
}
