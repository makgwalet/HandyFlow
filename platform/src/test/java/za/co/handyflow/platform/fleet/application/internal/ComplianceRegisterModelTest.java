package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.ComplianceRegisterModel.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ComplianceRegisterModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 1, 6, 0, 0, 0, ZoneId.of("Africa/Johannesburg"));

    private static Item expiry(String key, String status, LocalDate date, long days) { return new Item(key, status, date, days, null); }
    private static Item plain(String key, String status, String detail) { return new Item(key, status, null, null, detail); }

    private static VehicleIn bad() {
        return new VehicleIn("JK 17 LP GP", "Volvo FH 440", "EXPIRED", List.of(
                expiry("LICENCE_DISC", "VALID", LocalDate.of(2027, 6, 30), 211),
                expiry("ROADWORTHY", "EXPIRED", LocalDate.of(2026, 11, 14), -17),
                expiry("INSURANCE", "VALID", LocalDate.of(2027, 3, 31), 120),
                plain("TRACKING", "NOT_APPLICABLE", "Not required by insurer"),
                plain("SERVICE", "DUE", "1240 km since last service"),
                plain("INSPECTION", "DUE", "Overdue: Heavy truck pre-trip")));
    }

    private static VehicleIn good(String reg) {
        return new VehicleIn(reg, "Toyota Hilux", "VALID", List.of(
                expiry("LICENCE_DISC", "VALID", LocalDate.of(2027, 8, 10), 252),
                expiry("ROADWORTHY", "VALID", LocalDate.of(2027, 7, 2), 213),
                expiry("INSURANCE", "VALID", LocalDate.of(2027, 3, 31), 120),
                plain("TRACKING", "VALID", "device 1"), plain("SERVICE", "VALID", "3100 km"), plain("INSPECTION", "VALID", "up to date")));
    }

    @Test
    void worstVehicleIsFirstAndCountsAreRight() {
        VehicleIn soon = new VehicleIn("HX 42 JT GP", "Toyota Hilux", "EXPIRING_SOON", List.of(
                expiry("LICENCE_DISC", "EXPIRING_SOON", LocalDate.of(2026, 12, 18), 17),
                expiry("ROADWORTHY", "VALID", LocalDate.of(2027, 7, 2), 213)));
        ComplianceRegisterModel m = ComplianceRegisterModel.of("Kalahari Haulage", List.of(good("AA 1 GP"), soon, bad()), false, NOW);
        assertThat(m.rows()).extracting(Row::registration).containsExactly("JK 17 LP GP", "HX 42 JT GP", "AA 1 GP");
        assertThat(m.vehicleCount()).isEqualTo(3);
        assertThat(m.expiredVehicles()).isEqualTo(1);
        assertThat(m.expiredItems()).isEqualTo(1);
        assertThat(m.dueVehicles()).isEqualTo(2);   // a vehicle counts as due soon even if it is also expired
        assertThat(m.dueItems()).isEqualTo(3);      // service and inspection on the first vehicle, licence disc on the second
        assertThat(m.compliantVehicles()).isEqualTo(1);
        assertThat(m.headline()).isEqualTo("1 VEHICLE NON-COMPLIANT");
        assertThat(m.headlineTone()).isEqualTo("bad");
    }

    @Test
    void cellsReadLikeTheSampleRegister() {
        Row r = ComplianceRegisterModel.of("K", List.of(bad()), false, NOW).rows().get(0);
        assertThat(r.roadworthy()).isEqualTo(new Cell("bad", "14 Nov 2026", "expired 17 days"));
        assertThat(r.disc()).isEqualTo(new Cell("good", "30 Jun 2027", "valid"));
        assertThat(r.tracking()).isEqualTo(new Cell("none", "—", "not required"));
        assertThat(r.service().tone()).isEqualTo("warn");
        assertThat(r.overall()).isEqualTo("NON-COMPLIANT");
    }

    @Test
    void anAllGoodFleetSaysSo() {
        ComplianceRegisterModel m = ComplianceRegisterModel.of("K", List.of(good("A"), good("B")), false, NOW);
        assertThat(m.headline()).isEqualTo("ALL VEHICLES COMPLIANT");
        assertThat(m.compliantVehicles()).isEqualTo(2);
        assertThat(m.docNumber()).isEqualTo("CMP-2026-12-01");
        assertThat(m.footerText()).contains("CMP-2026-12-01").contains(m.fingerprint());
    }

    @Test
    void anEmptyFleetStillRenders() {
        ComplianceRegisterModel m = ComplianceRegisterModel.of("K", List.of(), false, NOW);
        assertThat(m.rows()).isEmpty();
        assertThat(m.headline()).isEqualTo("ALL VEHICLES COMPLIANT");
    }
}
