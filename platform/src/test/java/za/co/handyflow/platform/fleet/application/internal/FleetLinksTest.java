package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FleetLinksTest {
    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void recordLinksUseTheSectionIdsTheWebAppHas() {
        assertThat(FleetLinks.vehicle(ID)).isEqualTo("/fleet/vehicles?id=" + ID);
        assertThat(FleetLinks.driver(ID)).isEqualTo("/fleet/drivers?id=" + ID);
        assertThat(FleetLinks.inspection(ID)).isEqualTo("/fleet/inspections?id=" + ID);
        assertThat(FleetLinks.workOrder(ID)).isEqualTo("/fleet/workshop?id=" + ID);
    }

    @Test
    void sectionOnlyLinks() {
        assertThat(FleetLinks.accidents()).isEqualTo("/fleet/accidents");
        assertThat(FleetLinks.tyres()).isEqualTo("/fleet/tyres");
        assertThat(FleetLinks.batteries()).isEqualTo("/fleet/tyres");
        assertThat(FleetLinks.trips()).isEqualTo("/fleet/trips");
        assertThat(FleetLinks.defects()).isEqualTo("/fleet/defects");
    }
}
