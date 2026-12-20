package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.FleetImportRules.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FleetImportRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final VehicleContext EMPTY = new VehicleContext(Set.of(), Set.of(), Set.of(), TODAY);

    private static VehicleRow v(String reg, String make, String model) {
        return new VehicleRow(reg, make, model, "", "", "", "", "", "", "", "", "", "", "", "", "", "");
    }

    private static VehicleRow vFull(String reg, String year, String type, String fuel, String vin, String odo, String disc, String interval) {
        return new VehicleRow(reg, "Toyota", "Hilux", year, type, fuel, "White", vin, "", odo, disc, "", "", interval, "80", "2800", "note");
    }

    @Test
    void aMinimalRowGetsSafeDefaults() {
        VehicleResult r = FleetImportRules.planVehicles(List.of(v(" ca 123-456 ", "Toyota", "Hilux")), EMPTY).get(0);
        assertThat(r.status()).isEqualTo(FleetImportRules.OK);
        assertThat(r.line()).isEqualTo(2);
        VehicleParsed p = r.parsed();
        assertThat(p.registration()).isEqualTo("CA 123-456");
        assertThat(p.vehicleType()).isEqualTo("OTHER");
        assertThat(p.fuelType()).isEqualTo("DIESEL");
        assertThat(p.serviceIntervalKm()).isEqualTo(10_000);
        assertThat(p.odometer()).isZero();
    }

    @Test
    void aFullRowIsReadInSouthAfricanFormats() {
        VehicleParsed p = FleetImportRules.planVehicles(List.of(vFull("CA1", "2021", "pick-up", "petrol", "ab c 123", "154 320", "31/03/2027", "15000")), EMPTY).get(0).parsed();
        assertThat(p.vehicleType()).isEqualTo("BAKKIE");
        assertThat(p.fuelType()).isEqualTo("PETROL");
        assertThat(p.vin()).isEqualTo("ABC123");
        assertThat(p.odometer()).isEqualTo(154_320);
        assertThat(p.licenceDiscExpiry()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(p.serviceIntervalKm()).isEqualTo(15_000);
        assertThat(p.gvmKg()).isEqualTo(2800);
        assertThat(p.tankCapacityLitres()).isEqualByComparingTo("80");
    }

    @Test
    void isoDatesAndExcelStyleNumbersAreRead() {
        VehicleParsed p = FleetImportRules.planVehicles(List.of(vFull("CA2", "2020.0", "TRUCK", "", "", "98000.0", "2027-3-1", "")), EMPTY).get(0).parsed();
        assertThat(p.year()).isEqualTo(2020);
        assertThat(p.odometer()).isEqualTo(98_000);
        assertThat(p.licenceDiscExpiry()).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    void missingOrBadValuesAreRowErrorsNotCrashes() {
        List<VehicleResult> rs = FleetImportRules.planVehicles(List.of(
                v("", "Toyota", "Hilux"), v("CA3", "", "Hilux"),
                vFull("CA4", "1850", "", "", "", "", "", ""), vFull("CA5", "", "SPACESHIP", "", "", "", "", ""),
                vFull("CA6", "", "", "COAL", "", "", "", ""), vFull("CA7", "", "", "", "", "12abc", "", ""),
                vFull("CA8", "", "", "", "", "", "31 March", ""), vFull("CA9", "", "", "", "", "", "", "50")), EMPTY);
        assertThat(rs).extracting(VehicleResult::status).containsOnly(FleetImportRules.ERROR);
        assertThat(rs.get(0).message()).contains("registration");
        assertThat(rs.get(1).message()).contains("Make and model");
        assertThat(rs.get(2).message()).contains("Year");
        assertThat(rs.get(3).message()).contains("SPACESHIP").contains("BAKKIE");
        assertThat(rs.get(4).message()).contains("COAL");
        assertThat(rs.get(5).message()).contains("Odometer").contains("whole number");
        assertThat(rs.get(6).message()).contains("is not a date");
        assertThat(rs.get(7).message()).contains("Service interval");
        assertThat(rs.get(7).line()).isEqualTo(9);
    }

    @Test
    void duplicatesAreSkippedAndTheFirstRowWins() {
        VehicleContext ctx = new VehicleContext(Set.of("CA OLD"), Set.of("VINOLD"), Set.of("ENGOLD"), TODAY);
        List<VehicleResult> rs = FleetImportRules.planVehicles(List.of(
                v("ca  old", "Toyota", "Hilux"), v("CA NEW", "Ford", "Ranger"), v("ca new", "Ford", "Ranger"),
                vFull("CA V1", "", "", "", "vinold", "", "", ""), vFull("CA V2", "", "", "", "VINNEW", "", "", ""), vFull("CA V3", "", "", "", "vin new", "", "", "")), ctx);
        assertThat(rs.get(0).status()).isEqualTo(FleetImportRules.DUPLICATE);
        assertThat(rs.get(0).message()).contains("Already on file");
        assertThat(rs.get(1).status()).isEqualTo(FleetImportRules.OK);
        assertThat(rs.get(2).status()).isEqualTo(FleetImportRules.DUPLICATE);
        assertThat(rs.get(2).message()).contains("line 3");
        assertThat(rs.get(3).status()).isEqualTo(FleetImportRules.DUPLICATE);
        assertThat(rs.get(4).status()).isEqualTo(FleetImportRules.OK);
        assertThat(rs.get(5).status()).isEqualTo(FleetImportRules.DUPLICATE);
        assertThat(FleetImportRules.count(rs, FleetImportRules.OK)).isEqualTo(2);
        assertThat(FleetImportRules.count(rs, FleetImportRules.DUPLICATE)).isEqualTo(4);
    }

    @Test
    void anErrorRowDoesNotReserveItsRegistration() {
        List<VehicleResult> rs = FleetImportRules.planVehicles(List.of(vFull("CA X", "1800", "", "", "", "", "", ""), v("CA X", "Toyota", "Hilux")), EMPTY);
        assertThat(rs.get(0).status()).isEqualTo(FleetImportRules.ERROR);
        assertThat(rs.get(1).status()).isEqualTo(FleetImportRules.OK);
    }

    @Test
    void rowCountIsBounded() {
        FleetImportRules.requireRowCount(1);
        FleetImportRules.requireRowCount(500);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> FleetImportRules.requireRowCount(0));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> FleetImportRules.requireRowCount(501));
    }

    // ── drivers ──────────────────────────────────────────────────────────

    private static final DriverContext NO_DRIVERS = new DriverContext(Set.of(), Set.of(), TODAY);

    private static DriverRow d(String first, String last, String id, String licence, String code, String licenceExpiry, String prdpReq, String cat, String prdpExpiry) {
        return new DriverRow(first, last, "082 555 0101", "", id, licence, code, licenceExpiry, prdpReq, "", cat, prdpExpiry, "Operations");
    }

    @Test
    void aDriverRowIsRead() {
        DriverParsed p = FleetImportRules.planDrivers(List.of(
                d("Thabo", "Mokoena", "8001015009087", "ab 123", "ec1", "30/06/2028", "yes", "g", "2027-01-31")), NO_DRIVERS).get(0).parsed();
        assertThat(p.licenseCode()).isEqualTo("EC1");
        assertThat(p.licenseNumber()).isEqualTo("AB123");
        assertThat(p.prdpRequired()).isTrue();
        assertThat(p.prdpCategory()).isEqualTo("G");
        assertThat(p.prdpExpiry()).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(p.department()).isEqualTo("Operations");
    }

    @Test
    void theIdCheckDigitIsCheckedOnlyForThirteenDigits() {
        assertThat(FleetImportRules.luhnOk("8001015009087")).isTrue();
        assertThat(FleetImportRules.luhnOk("8001015009088")).isFalse();
        List<DriverResult> rs = FleetImportRules.planDrivers(List.of(
                d("A", "One", "8001015009088", "", "", "", "", "", ""), d("B", "Two", "A1234567", "", "", "", "", "", "")), NO_DRIVERS);
        assertThat(rs.get(0).status()).isEqualTo(FleetImportRules.ERROR);
        assertThat(rs.get(0).message()).contains("check digit");
        assertThat(rs.get(1).status()).isEqualTo(FleetImportRules.OK);   // a passport number is not a 13-digit ID
    }

    @Test
    void aPrdpNeedsItsExpiry() {
        DriverResult r = FleetImportRules.planDrivers(List.of(d("A", "One", "", "", "C", "", "yes", "P", "")), NO_DRIVERS).get(0);
        assertThat(r.status()).isEqualTo(FleetImportRules.ERROR);
        assertThat(r.message()).contains("PrDP needs its expiry");
        assertThat(FleetImportRules.planDrivers(List.of(d("A", "One", "", "", "C", "", "no", "", "")), NO_DRIVERS).get(0).parsed().prdpRequired()).isFalse();
    }

    @Test
    void badDriverValuesAreRowErrors() {
        List<DriverResult> rs = FleetImportRules.planDrivers(List.of(
                d("", "Last", "", "", "", "", "", "", ""), d("A", "B", "", "", "Z9", "", "", "", ""),
                d("A", "B", "", "", "", "", "maybe", "", ""), d("A", "B", "", "", "", "", "yes", "X", "2027-01-01"),
                new DriverRow("A", "B", "", "not an email", "", "", "", "", "", "", "", "", "")), NO_DRIVERS);
        assertThat(rs).extracting(DriverResult::status).containsOnly(FleetImportRules.ERROR);
        assertThat(rs.get(0).message()).contains("First name and last name");
        assertThat(rs.get(1).message()).contains("Z9");
        assertThat(rs.get(2).message()).contains("Yes or No");
        assertThat(rs.get(3).message()).contains("category");
        assertThat(rs.get(4).message()).contains("email");
    }

    @Test
    void driverDuplicatesAreSkipped() {
        DriverContext ctx = new DriverContext(Set.of("8001015009087"), Set.of("LIC1"), TODAY);
        List<DriverResult> rs = FleetImportRules.planDrivers(List.of(
                d("A", "One", "8001015009087", "", "", "", "", "", ""), d("B", "Two", "", "lic1", "", "", "", "", ""),
                d("C", "Three", "A777", "", "", "", "", "", ""), d("D", "Four", "a777", "", "", "", "", "", "")), ctx);
        assertThat(rs).extracting(DriverResult::status).containsExactly(
                FleetImportRules.DUPLICATE, FleetImportRules.DUPLICATE, FleetImportRules.OK, FleetImportRules.DUPLICATE);
        assertThat(rs.get(3).message()).contains("line 4");
    }
}
