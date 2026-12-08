package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.Category;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.VehicleInput;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FleetCostReportTest {

    private static final LocalDate FROM = LocalDate.of(2026, 6, 1);
    private static final LocalDate TO = LocalDate.of(2026, 6, 30);

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static VehicleInput v(String reg, int km, Map<Category, BigDecimal> costs) {
        return new VehicleInput(UUID.randomUUID(), reg, "Make", "Model", km, costs);
    }

    @Test
    void addsEveryCategoryIntoTheVehicleTotal() {
        var r = FleetCostReport.build(FROM, TO, List.of(v("A", 1000, Map.of(
                Category.SERVICE, d("500"), Category.FUEL, d("1500"), Category.TYRES, d("800"),
                Category.INSURANCE, d("200.50"), Category.ACCIDENT, d("1000"), Category.BATTERIES, d("99.50")))));
        var row = r.rows().get(0);
        assertThat(row.total()).isEqualByComparingTo("4100.00");
        assertThat(row.costPerKm()).isEqualByComparingTo("4.10");
        assertThat(r.fleetTotal()).isEqualByComparingTo("4100.00");
    }

    @Test
    void fleetTotalsAndSharesAddUp() {
        var r = FleetCostReport.build(FROM, TO, List.of(
                v("A", 100, Map.of(Category.FUEL, d("300"))),
                v("B", 100, Map.of(Category.FUEL, d("100"), Category.SERVICE, d("600")))));
        assertThat(r.categoryTotals().get(Category.FUEL)).isEqualByComparingTo("400.00");
        assertThat(r.categoryTotals().get(Category.SERVICE)).isEqualByComparingTo("600.00");
        assertThat(r.fleetTotal()).isEqualByComparingTo("1000.00");
        assertThat(r.fleetKm()).isEqualTo(200);
        assertThat(r.fleetCostPerKm()).isEqualByComparingTo("5.00");
        assertThat(r.categoryShares().get(Category.FUEL)).isEqualByComparingTo("40.0");
        assertThat(r.categoryShares().get(Category.SERVICE)).isEqualByComparingTo("60.0");
    }

    @Test
    void vehicleWithNoKmHasNoCostPerKmAndSortsLast() {
        var r = FleetCostReport.build(FROM, TO, List.of(
                v("NOKM", 0, Map.of(Category.INSURANCE, d("5000"))),
                v("CHEAP", 100, Map.of(Category.FUEL, d("100"))),
                v("DEAR", 100, Map.of(Category.FUEL, d("900")))));
        assertThat(r.rows()).extracting(FleetCostReport.Row::registration).containsExactly("DEAR", "CHEAP", "NOKM");
        assertThat(r.rows().get(2).costPerKm()).isNull();
    }

    @Test
    void idleVehiclesAreLeftOut() {
        var r = FleetCostReport.build(FROM, TO, List.of(v("IDLE", 0, Map.of()), v("USED", 10, Map.of())));
        assertThat(r.rows()).extracting(FleetCostReport.Row::registration).containsExactly("USED");
    }

    @Test
    void emptyReportHasNoCostPerKm() {
        var r = FleetCostReport.build(FROM, TO, List.of());
        assertThat(r.fleetTotal()).isEqualByComparingTo("0");
        assertThat(r.fleetCostPerKm()).isNull();
        assertThat(r.categoryShares().get(Category.FUEL)).isEqualByComparingTo("0");
    }
}
