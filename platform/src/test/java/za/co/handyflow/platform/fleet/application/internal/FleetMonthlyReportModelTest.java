package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.Category;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.VehicleInput;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FleetMonthlyReportModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 1, 8, 0, 0, 0, ZoneId.of("Africa/Johannesburg"));
    private static final YearMonth NOV = YearMonth.of(2026, 11);

    private static VehicleInput v(String reg, int km, Map<Category, BigDecimal> c) {
        return new VehicleInput(UUID.randomUUID(), reg, "Toyota", "Hilux", km, c);
    }

    private static FleetCostReport report(LocalDate from, LocalDate to, VehicleInput... vs) {
        return FleetCostReport.build(from, to, List.of(vs));
    }

    private static final FleetCostReport CUR = report(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
            v("DEAR", 100, Map.of(Category.FUEL, new BigDecimal("1000"), Category.SERVICE, new BigDecimal("1200"))),
            v("CHEAP", 1000, Map.of(Category.FUEL, new BigDecimal("500"))));
    private static final FleetCostReport PREV = report(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
            v("DEAR", 100, Map.of(Category.FUEL, new BigDecimal("2000"))));

    @Test
    void numbersAndLabels() {
        var m = FleetMonthlyReportModel.of("Kalahari Haulage", NOV, CUR, PREV, NOW);
        assertThat(m.docNumber()).isEqualTo("FR-2026-11");
        assertThat(m.monthLabel()).isEqualTo("November 2026");
        assertThat(m.totalCost()).isEqualTo("R 2 700.00");
        assertThat(m.totalKm()).isEqualTo("1100 km");
        assertThat(m.footerText()).startsWith("FR-2026-11 · Issued 1 Dec 2026, 08:00 SAST · Fingerprint ");
    }

    @Test
    void changeAgainstLastMonthAndTone() {
        var m = FleetMonthlyReportModel.of("K", NOV, CUR, PREV, NOW);
        assertThat(m.totalChange()).isEqualTo("+35.0%");      // 2700 against 2000
        assertThat(m.changeTone()).isEqualTo("bad");
        var fuel = m.types().stream().filter(t -> t.label().equals("Fuel")).findFirst().orElseThrow();
        assertThat(fuel.change()).isEqualTo("−25.0%");       // 1500 against 2000
        assertThat(fuel.changeTone()).isEqualTo("good");
        var service = m.types().stream().filter(t -> t.label().startsWith("Service")).findFirst().orElseThrow();
        assertThat(service.change()).isEqualTo("—");         // nothing last month to compare with
    }

    @Test
    void typesWithNothingAreLeftOut() {
        var m = FleetMonthlyReportModel.of("K", NOV, CUR, PREV, NOW);
        assertThat(m.types()).extracting(FleetMonthlyReportModel.TypeRow::label).containsExactly("Service and workshop", "Fuel");
    }

    @Test
    void highlightsNameTheBiggestCostAndTheDearestVehicle() {
        var m = FleetMonthlyReportModel.of("K", NOV, CUR, PREV, NOW);
        assertThat(m.highlights().get(0)).contains("Fuel was the biggest cost").contains("R 1 500.00").contains("55.6%");
        assertThat(m.highlights()).anyMatch(h -> h.startsWith("DEAR cost the most per km: R 22.00 over 100 km"));
        assertThat(m.highlights()).anyMatch(h -> h.contains("up 35.0% on October 2026"));
    }

    @Test
    void noPreviousMonthMeansNoComparison() {
        var m = FleetMonthlyReportModel.of("K", NOV, CUR, null, NOW);
        assertThat(m.totalChange()).isEqualTo("—");
        assertThat(m.changeTone()).isEqualTo("none");
    }

    @Test
    void emptyMonthSaysSo() {
        var empty = report(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        var m = FleetMonthlyReportModel.of("K", NOV, empty, null, NOW);
        assertThat(m.highlights()).containsExactly("No cost was recorded for this month.");
        assertThat(m.costPerKm()).isEqualTo("—");
    }

    @Test
    void vehicleListIsCappedAtTwentyFive() {
        VehicleInput[] many = new VehicleInput[30];
        for (int i = 0; i < 30; i++) many[i] = v("V" + i, 10, Map.of(Category.FUEL, BigDecimal.valueOf(100 + i)));
        var m = FleetMonthlyReportModel.of("K", NOV, report(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), many), null, NOW);
        assertThat(m.vehicles()).hasSize(25);
        assertThat(m.moreVehicles()).isTrue();
        assertThat(m.vehicleCount()).isEqualTo(30);
    }
}
