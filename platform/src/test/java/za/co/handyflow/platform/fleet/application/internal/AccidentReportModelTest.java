package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.AccidentReportModel.Input;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AccidentReportModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 1, 14, 2, 0, 0, ZoneId.of("Africa/Johannesburg"));

    private static Input input(String otherReg, String claimStatus, int injuries, int fatalities, boolean drivable) {
        return new Input("Kalahari Haulage", "ACC-2026-0031", "UNDER_ASSESSMENT", Instant.parse("2026-11-18T14:25:00Z"),
                "N12 eastbound, Benoni", "HX 42 JT GP", "Toyota Hilux", "Thabo Mokoena", "B", LocalDate.of(2029, 5, 1), "4021 0003 8817",
                "RAIN", "WET", drivable, injuries, fatalities, "Rear-end collision", "Ayanda Zulu 083 300 4129",
                otherReg, "Lerato Khumalo", null, "OUTsurance", null,
                "Benoni SAPS", "AR 412/11/2026", null,
                new BigDecimal("38650"), "Benoni Panelbeaters", null, null, List.of("WO-2026-0352"),
                claimStatus, "Santam Commercial", "SNT-MC-8840217", new BigDecimal("7500"), null, null, null, null, null, null,
                List.of(), List.of());
    }

    @Test
    void sampleFieldsComeOutFormatted() {
        AccidentReportModel m = AccidentReportModel.of(input("FT 81 WS GP", "ASSESSING", 1, 0, true), NOW);
        assertThat(m.status()).isEqualTo("UNDER ASSESSMENT");
        assertThat(m.statusTone()).isEqualTo("warn");
        assertThat(m.date()).isEqualTo("18 Nov 2026");
        assertThat(m.time()).isEqualTo("16:25");
        assertThat(m.weather()).isEqualTo("Rain");
        assertThat(m.road()).isEqualTo("Wet");
        assertThat(m.summary()).isEqualTo("1 injured · vehicle drivable");
        assertThat(m.estimatedDamage()).isEqualTo("R 38 650.00");
        assertThat(m.excess()).isEqualTo("R 7 500.00");
        assertThat(m.claimStatus()).isEqualTo("Under assessment");
        assertThat(m.licence()).isEqualTo("Code B · valid to 1 May 2029");
        assertThat(m.hasOtherParty()).isTrue();
        assertThat(m.repairCost()).isEqualTo("—");
        assertThat(m.workOrders()).containsExactly("WO-2026-0352");
        assertThat(m.footerText()).contains("ACC-2026-0031").contains(m.fingerprint());
    }

    @Test
    void licenceNumberIsMaskedToTheLastFour() {
        assertThat(AccidentReportModel.of(input(null, "NOT_CLAIMED", 0, 0, true), NOW).licenceNumber()).isEqualTo("•••• 8817");
        assertThat(AccidentReportModel.mask(null)).isEqualTo("—");
        assertThat(AccidentReportModel.mask("123")).isEqualTo("••••");
    }

    @Test
    void noOtherPartyHidesThatSectionAndFatalitiesShowInTheSummary() {
        AccidentReportModel m = AccidentReportModel.of(input(null, "NOT_CLAIMED", 2, 1, false), NOW);
        Input in = input(null, "NOT_CLAIMED", 2, 1, false);
        assertThat(m.summary()).isEqualTo("1 fatal · 2 injured · vehicle not drivable");
        assertThat(m.drivable()).isEqualTo("No");
        // other driver and insurer were typed, so the section still shows
        assertThat(m.hasOtherParty()).isTrue();
        Input none = new Input(in.company(), in.reference(), in.status(), in.occurredAt(), in.location(), in.registration(), in.vehicle(),
                in.driverName(), null, null, null, null, null, true, 0, 0, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(), "NOT_CLAIMED", null, null, null, null, null, null, null, null, null,
                List.of(), List.of());
        assertThat(AccidentReportModel.of(none, NOW).hasOtherParty()).isFalse();
        assertThat(AccidentReportModel.of(none, NOW).licence()).isEqualTo("—");
    }

    @Test
    void closedIsGoodAndWrittenOffIsBad() {
        assertThat(AccidentReportModel.tone("CLOSED")).isEqualTo("good");
        assertThat(AccidentReportModel.tone("WRITTEN_OFF")).isEqualTo("bad");
    }
}
