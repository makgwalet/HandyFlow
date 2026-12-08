package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.InspectionReportModel.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InspectionReportModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 1, 14, 2, 0, 0, ZoneId.of("Africa/Johannesburg"));
    private static final Instant DONE = Instant.parse("2026-12-01T03:58:00Z");

    private static Input input(List<Item> items, List<Defect> defects, Instant completed, String verdict) {
        return new Input("Kalahari Haulage", "0a1b2c3d-1111-2222-3333-444455556666", "Heavy truck pre-trip", "PRE_TRIP", verdict,
                "COMPLETED", DONE, completed, 412806, "Sipho Ndlovu", null, "JK 17 LP GP", "Volvo FH 440", "YV2RT40A9KB914332",
                null, items, defects, null, null, null, null, List.of());
    }

    private static Item item(String section, String label, String severity, String outcome) {
        return new Item(section, label, severity, outcome, null);
    }

    @Test
    void aFailedSafetyItemMakesTheVehicleNotSafe() {
        InspectionReportModel m = InspectionReportModel.of(input(List.of(
                item("Tyres", "Tread depth", "CRITICAL", "FAIL"),
                item("Tyres", "Spare wheel", "LOW", "PASS"),
                item("Lights", "Tail lamp", "MEDIUM", "FAIL"),
                item("Engine", "AdBlue", "LOW", "NOT_APPLICABLE")), List.of(), DONE, "FAIL"), NOW);
        assertThat(m.headline()).isEqualTo("NOT SAFE — REPAIR BEFORE USE");
        assertThat(m.headlineTone()).isEqualTo("bad");
        assertThat(m.passCount()).isEqualTo(1);
        assertThat(m.failCount()).isEqualTo(2);
        assertThat(m.naCount()).isEqualTo(1);
        assertThat(m.checkedCount()).isEqualTo(4);
        assertThat(m.groups()).extracting(Group::title).containsExactly("Tyres", "Lights", "Engine");
        assertThat(m.groups().get(0).checks().get(0).safety()).isTrue();
        assertThat(m.groups().get(2).checks().get(0).outcome()).isEqualTo("N/A");
    }

    @Test
    void aNonSafetyFailIsDefectsFoundAndACleanRunIsSafe() {
        assertThat(InspectionReportModel.of(input(List.of(item("Lights", "Tail lamp", "MEDIUM", "FAIL")), List.of(), DONE, "FAIL"), NOW)
                .headline()).isEqualTo("DEFECTS FOUND");
        assertThat(InspectionReportModel.of(input(List.of(item("Lights", "Tail lamp", "MEDIUM", "PASS")), List.of(), DONE, "PASS"), NOW)
                .headline()).isEqualTo("SAFE TO USE");
    }

    @Test
    void anUnfinishedInspectionIsInProgress() {
        assertThat(InspectionReportModel.of(input(List.of(), List.of(), null, null), NOW).headline()).isEqualTo("IN PROGRESS");
    }

    @Test
    void defectSeverityWordsAndNumbering() {
        InspectionReportModel m = InspectionReportModel.of(input(List.of(), List.of(
                new Defect("DEF-1", "Tyre", "CRITICAL", "0.8 mm", "Tyres — tread"),
                new Defect("DEF-2", "Lamp", "LOW", "cracked", null)), DONE, "FAIL"), NOW);
        assertThat(m.defects()).extracting(DefectRow::severity).containsExactly("SAFETY", "MINOR");
        assertThat(m.defects().get(1).item()).isEqualTo("Lamp");
        assertThat(m.docNumber()).isEqualTo("INS-2026-0A1B2C");
        assertThat(m.type()).isEqualTo("Pre-trip");
        assertThat(m.footerText()).contains(m.docNumber()).contains(m.fingerprint());
    }

    @Test
    void photosAreLaidOutThreeToARow() {
        PhotoView p = new PhotoView("c", "data:image/png;base64,AAAA");
        Input in = input(List.of(), List.of(), DONE, "PASS");
        Input withPhotos = new Input(in.company(), in.inspectionId(), in.template(), in.type(), in.verdict(), in.status(), in.started(),
                in.completed(), in.odometer(), in.inspector(), in.driver(), in.registration(), in.vehicle(), in.vin(), null,
                in.items(), in.defects(), null, null, null, null, List.of(p, p, p, p));
        assertThat(InspectionReportModel.of(withPhotos, NOW).photoRows()).hasSize(2);
    }
}
