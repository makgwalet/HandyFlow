package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VehicleOdometerCorrectionTest {
    private Vehicle vehicle() {
        return Vehicle.create(TenantId.of(UUID.randomUUID()), "FARM 001 GP", "John Deere", "6120M", 2021, "Green", null, "TRACTOR", "DIESEL",
                null, null, null, null, null, 10000, null, null, null);
    }

    @Test
    void normalUpdateStillRefusesALowerReading() {
        Vehicle v = vehicle();
        v.updateOdometer(150_000);
        assertThatThrownBy(() -> v.updateOdometer(100_000)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void correctionMayGoDownAndPullsLastServiceWithIt() {
        Vehicle v = vehicle();
        v.updateOdometer(1_500_000);
        v.recordService(1_500_000);
        v.correctOdometer(150_000);
        assertThat(v.getCurrentOdometer()).isEqualTo(150_000);
        assertThat(v.getLastServiceKm()).isEqualTo(150_000);
        v.updateOdometer(150_500); // and it counts up again from the corrected value
        assertThat(v.getCurrentOdometer()).isEqualTo(150_500);
    }
}
