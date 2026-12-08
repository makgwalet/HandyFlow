package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.VehicleHistoryModel.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VehicleHistoryModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 7, 9, 30, 0, 0, ZoneId.of("Africa/Johannesburg"));

    private static Input input(List<ServiceIn> services, List<AccidentIn> accidents) {
        return new Input("KL 12 AB GP", "Toyota", "Hilux", 2021, null, "AHT123", null, "BAKKIE", "DIESEL", "AVAILABLE", "ACTIVE", 123456,
                "FINANCED", LocalDate.of(2021, 3, 1), new BigDecimal("450000"), null, null,
                services, accidents, List.of(), List.of(),
                new BigDecimal("12000"), new BigDecimal("30000"), new BigDecimal("8000.50"), new BigDecimal("50000.50"), 10000,
                new BigDecimal("5.00"));
    }

    private static final List<ServiceIn> SERVICES = List.of(
            new ServiceIn(LocalDate.of(2026, 1, 10), "SERVICE", "Oil and filters", 110000, "Toyota Pretoria", new BigDecimal("2040")),
            new ServiceIn(LocalDate.of(2026, 9, 5), "REPAIR", "Brake pads", 120000, null, null));

    @Test
    void docNumberAndFooter() {
        var m = VehicleHistoryModel.of("Kalahari", input(SERVICES, List.of()), NOW);
        assertThat(m.docNumber()).isEqualTo("VHR-2026-KL12ABGP");
        assertThat(m.footerText()).startsWith("VHR-2026-KL12ABGP · Issued 7 Dec 2026, 09:30 SAST · Fingerprint ");
    }

    @Test
    void servicesNewestFirstWithMissingValuesShownAsDash() {
        var m = VehicleHistoryModel.of("K", input(SERVICES, List.of()), NOW);
        assertThat(m.services()).extracting(ServiceRow::date).containsExactly("5 Sep 2026", "10 Jan 2026");
        assertThat(m.services().get(0).cost()).isEqualTo("—");
        assertThat(m.services().get(1).cost()).isEqualTo("R 2 040.00");
        assertThat(m.services().get(1).odometer()).isEqualTo("110 000 km");
        assertThat(m.serviceCount()).isEqualTo(2);
    }

    @Test
    void blankFieldsAreLeftOutOfIdentityAndOwnership() {
        var m = VehicleHistoryModel.of("K", input(SERVICES, List.of()), NOW);
        assertThat(m.identity()).extracting(Field::label).contains("VIN").doesNotContain("Colour", "Engine number");
        assertThat(m.ownership()).extracting(Field::label).containsExactly("Acquired by", "Purchase date", "Purchase price");
        assertThat(m.ownership().get(0).value()).isEqualTo("Financed");
    }

    @Test
    void lifetimeCostLines() {
        var m = VehicleHistoryModel.of("K", input(SERVICES, List.of()), NOW);
        assertThat(m.costs()).extracting(Field::value).containsExactly(
                "R 12 000.00", "R 30 000.00", "R 8 000.50", "R 50 000.50", "10 000 km", "R 5.00");
    }

    @Test
    void emptySectionsAreFlaggedAsAbsent() {
        var m = VehicleHistoryModel.of("K", input(List.of(), List.of()), NOW);
        assertThat(m.hasServices()).isFalse();
        assertThat(m.hasAccidents()).isFalse();
        assertThat(m.hasCorrections()).isFalse();
        assertThat(m.hasEvents()).isFalse();
        assertThat(m.summary()).extracting(Field::label).doesNotContain("Last service");
    }

    @Test
    void accidentsListedWithStatusWords() {
        var acc = List.of(new AccidentIn(LocalDate.of(2026, 10, 1), "ACC-1", "N1 near Polokwane", "IN_REPAIR", new BigDecimal("18000")));
        var m = VehicleHistoryModel.of("K", input(SERVICES, acc), NOW);
        assertThat(m.accidents()).hasSize(1);
        assertThat(m.accidents().get(0).status()).isEqualTo("In repair");
        assertThat(m.accidents().get(0).repairCost()).isEqualTo("R 18 000.00");
    }

    @Test
    void serviceListCappedAtForty() {
        var many = new java.util.ArrayList<ServiceIn>();
        for (int i = 0; i < 55; i++) many.add(new ServiceIn(LocalDate.of(2026, 1, 1).plusDays(i), "SERVICE", "x", null, null, BigDecimal.TEN));
        var m = VehicleHistoryModel.of("K", input(many, List.of()), NOW);
        assertThat(m.services()).hasSize(40);
        assertThat(m.serviceCount()).isEqualTo(55);
    }
}
