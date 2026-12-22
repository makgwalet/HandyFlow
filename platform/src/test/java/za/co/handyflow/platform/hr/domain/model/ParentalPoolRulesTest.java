package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Day figures here are made up for the tests; the code holds no statutory number. */
class ParentalPoolRulesTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test
    void theLabelHoldsNoIdNumber() {
        assertThat(ParentalPoolRules.labelProblem("Dube family") == null).isTrue();
        assertThat(ParentalPoolRules.labelProblem(null) != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("   ") != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("a".repeat(80)) == null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("a".repeat(81)) != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("child 0101015009087") != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("child 010101 5009 087") != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("child 010101-5009-087") != null).isTrue();
        assertThat(ParentalPoolRules.labelProblem("ref 123456789012") == null).isTrue();
    }

    @Test
    void aReasonAndATotalAreRequired() {
        assertThat(ParentalPoolRules.reasonProblem("abcd") != null).isTrue();
        assertThat(ParentalPoolRules.reasonProblem("  abcd ") != null).isTrue();
        assertThat(ParentalPoolRules.reasonProblem("abcde") == null).isTrue();
        assertThat(ParentalPoolRules.reasonProblem(null) != null).isTrue();
        assertThat(ParentalPoolRules.totalProblem(null) != null).isTrue();
        assertThat(ParentalPoolRules.totalProblem(d("0")) != null).isTrue();
        assertThat(ParentalPoolRules.totalProblem(d("-1")) != null).isTrue();
        assertThat(ParentalPoolRules.totalProblem(d("365")) == null).isTrue();
        assertThat(ParentalPoolRules.totalProblem(d("365.01")) != null).isTrue();
    }

    @Test
    void sharesCannotTogetherExceedThePool() {
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("0"), d("100"), d("0"), true, 0) == null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("365"), d("0"), d("365"), d("0"), true, 0) == null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("60"), d("40"), d("0"), true, 1) == null).isTrue();
        String over = ParentalPoolRules.allocationProblem(d("100"), d("60"), d("40.01"), d("0"), true, 1);
        assertThat(over).isEqualTo("Only 40 days of the pool are left for this person.");
        assertThat(ParentalPoolRules.allocationProblem(d("100"), null, d("0"), null, true, 0) == null).isTrue();
    }

    @Test
    void atMostTwoPeopleShareAPool() {
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("10"), d("10"), d("0"), true, 2) != null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("10"), d("10"), d("0"), true, 1) == null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("10"), d("20"), d("0"), false, 2) == null).isTrue();
        assertThat(ParentalPoolRules.MAX_PARENTS == 2).isTrue();
    }

    @Test
    void aShareCannotGoBelowWhatIsAlreadyOnTheBalance() {
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("0"), d("29.99"), d("30"), false, 1) != null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("0"), d("30"), d("30"), false, 1) == null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("0"), d("-1"), d("0"), true, 0) != null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("100"), d("0"), null, d("0"), true, 0) != null).isTrue();
        assertThat(ParentalPoolRules.allocationProblem(d("1000"), d("0"), d("365.01"), d("0"), true, 0) != null).isTrue();
    }

    @Test
    void putOnBalanceAddsOnlyWhatIsNotThereYet() {
        assertThat(ParentalPoolRules.toApply(d("30"), d("0")).compareTo(d("30")) == 0).isTrue();
        assertThat(ParentalPoolRules.toApply(d("30"), d("12.5")).compareTo(d("17.5")) == 0).isTrue();
        assertThat(ParentalPoolRules.toApply(d("30"), d("30")).signum() == 0).isTrue();
        assertThat(ParentalPoolRules.toApply(d("10"), d("30")).signum() == 0).isTrue();
        assertThat(ParentalPoolRules.toApply(null, null).signum() == 0).isTrue();
    }

    @Test
    void thePoolCannotBeLoweredBelowWhatTheParentsHold() {
        assertThat(ParentalPoolRules.lowerTotalProblem(d("79.99"), d("80")) != null).isTrue();
        assertThat(ParentalPoolRules.lowerTotalProblem(d("80"), d("80")) == null).isTrue();
        assertThat(ParentalPoolRules.lowerTotalProblem(d("10"), null) == null).isTrue();
        assertThat(ParentalPoolRules.left(d("100"), d("65.5")).compareTo(d("34.5")) == 0).isTrue();
    }
}
