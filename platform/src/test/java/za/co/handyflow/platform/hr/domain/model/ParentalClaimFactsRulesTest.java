package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.hr.domain.model.ParentalClaimFactsRules.*;

class ParentalClaimFactsRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate day(String s) { return LocalDate.parse(s); }
    private static Leave leave(String status) { return new Leave("MATERNITY", day("2026-10-01"), day("2027-01-31"), d("84"), status); }
    private static Pay pay() { return new Pay(day("2026-09-01"), day("2026-09-30"), day("2026-09-25"), d("20000.00"), d("177.12"), d("177.12")); }
    private static Facts facts(String id, String ref, List<Leave> l, List<Pay> p) {
        return new Facts("E-7", "Dube", "Thandi", id, null, day("2020-03-01"), ref, 12, day("2026-01-01"), day("2026-12-22"), l, p);
    }

    @Test void monthsAreBetweenOneAndTwentyFour() {
        assertThat(monthsProblem(0) != null).isTrue();
        assertThat(monthsProblem(1) == null).isTrue();
        assertThat(monthsProblem(24) == null).isTrue();
        assertThat(monthsProblem(25) != null).isTrue();
        assertThat(DEFAULT_MONTHS == 12 && MAX_MONTHS == 24).isTrue();
    }

    @Test void theWindowStartsOnTheFirstOfTheMonthAndCountsTheCurrentMonth() {
        assertThat(payFrom(day("2026-12-22"), 1).equals(day("2026-12-01"))).isTrue();
        assertThat(payFrom(day("2026-12-22"), 12).equals(day("2026-01-01"))).isTrue();
        assertThat(payFrom(day("2026-03-31"), 3).equals(day("2026-01-01"))).isTrue();
    }

    @Test void onlyTheThreeParentalTypesAreIncluded() {
        assertThat(LEAVE_TYPES.equals(List.of("MATERNITY", "PATERNITY", "PARENTAL"))).isTrue();
    }

    @Test void gapsNameEachMissingFact() {
        assertThat(gaps(facts("8001015009087", "123", List.of(leave("APPROVED")), List.of(pay()))).isEmpty()).isTrue();
        assertThat(gaps(facts(null, "123", List.of(leave("APPROVED")), List.of(pay()))).get(0)).contains("ID or passport");
        assertThat(gaps(facts("  ", "123", List.of(leave("APPROVED")), List.of(pay()))).size() == 1).isTrue();
        assertThat(gaps(facts("1", null, List.of(leave("APPROVED")), List.of(pay()))).get(0)).contains("UIF reference");
        assertThat(gaps(facts("1", " ", List.of(leave("APPROVED")), List.of(pay()))).size() == 1).isTrue();
        assertThat(gaps(facts("1", "123", List.of(), List.of(pay()))).get(0)).contains("No maternity");
        assertThat(gaps(facts("1", "123", List.of(leave("PENDING")), List.of(pay()))).get(0)).contains("approved");
        assertThat(gaps(facts("1", "123", List.of(leave("PENDING"), leave("APPROVED")), List.of(pay()))).isEmpty()).isTrue();
        assertThat(gaps(facts("1", "123", List.of(leave("APPROVED")), List.of())).get(0)).contains("No payslips");
    }

    @Test void theFileNameKeepsOnlyLettersAndDigits() {
        assertThat(filename("E-7").equals("UIF-claim-facts-E7.csv")).isTrue();
        assertThat(filename("../x\"y").equals("UIF-claim-facts-xy.csv")).isTrue();
        assertThat(filename(null).equals("UIF-claim-facts.csv")).isTrue();
        assertThat(filename("--").equals("UIF-claim-facts.csv")).isTrue();
    }

    @Test void theFileHoldsTheFactsAndNeutralisesFormulas() {
        String c = csv(new Facts("=E1", "Du,be", "Thandi", "8001015009087", "P1", day("2020-03-01"), "123456", 12, day("2026-01-01"), day("2026-12-22"), List.of(leave("APPROVED")), List.of(pay())));
        assertThat(c.startsWith("﻿")).isTrue();
        assertThat(c).contains("Employee number,'=E1").contains("Surname,\"Du,be\"").contains("ID number,8001015009087").contains("Passport number,P1");
        assertThat(c).contains("Employment start date,2020-03-01").contains("Employer UIF reference,123456");
        assertThat(c).contains("MATERNITY,2026-10-01,2027-01-31,84,APPROVED");
        assertThat(c).contains("2026-09-01,2026-09-30,2026-09-25,20000.00,177.12,177.12");
        assertThat(c).contains("paid 2026-01-01 to 2026-12-22 (12 months)").contains("Nothing missing");
        assertThat(c).contains("not the Department's form").contains("not the form's rule");
    }

    @Test void theFileListsWhatIsMissing() {
        String c = csv(facts(null, null, List.of(), List.of()));
        assertThat(c).contains("No ID or passport number").contains("UIF reference is not set").contains("No maternity").contains("No payslips");
        assertThat(c.contains("Nothing missing")).isFalse();
    }
}
