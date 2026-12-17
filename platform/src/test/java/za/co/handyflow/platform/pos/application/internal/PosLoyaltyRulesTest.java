package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.pos.application.internal.PosLoyaltyRules.*;

class PosLoyaltyRulesTest {

    @Test void enrolmentNeedsTheProgrammeOnAFoundUnblockedCustomerWithRecordedConsent() {
        assertThat(enrolProblem(true, true, false, true)).isNull();
        assertThat(enrolProblem(false, true, false, true)).contains("not turned on");
        assertThat(enrolProblem(true, false, false, true)).contains("not found");
        assertThat(enrolProblem(true, true, true, true)).contains("blocked");
        assertThat(enrolProblem(true, true, false, false)).isEqualTo(NEEDS_CONSENT).contains("LOYALTY");
    }

    @Test void theProgrammeBeingOffComesFirstSoNothingAboutACustomerIsRevealed() {
        assertThat(enrolProblem(false, false, true, false)).contains("not turned on");
    }

    @Test void aMemberIsWithdrawnOnceAndWithAReason() {
        assertThat(withdrawProblem(ACTIVE, "Asked to leave")).isNull();
        assertThat(withdrawProblem(ACTIVE, " ")).contains("why");
        assertThat(withdrawProblem(ACTIVE, null)).contains("why");
        assertThat(withdrawProblem(WITHDRAWN, "x")).contains("already");
    }

    @Test void theSettingsNeedAnAnswer() {
        assertThat(settingsProblem(true)).isNull();
        assertThat(settingsProblem(false)).isNull();
        assertThat(settingsProblem(null)).isNotNull();
    }

    @Test void pointsAreWholeAndRoundedDownAndNothingWithoutARateOrSpend() {
        assertThat(points(new java.math.BigDecimal("115.50"), new java.math.BigDecimal("1.5"))).isEqualTo(173);
        assertThat(points(new java.math.BigDecimal("99.99"), java.math.BigDecimal.ONE)).isEqualTo(99);
        assertThat(points(new java.math.BigDecimal("0.99"), java.math.BigDecimal.ONE)).isZero();
        assertThat(points(new java.math.BigDecimal("100"), null)).isZero();
        assertThat(points(new java.math.BigDecimal("100"), java.math.BigDecimal.ZERO)).isZero();
        assertThat(points(null, java.math.BigDecimal.ONE)).isZero();
        assertThat(points(new java.math.BigDecimal("-50"), java.math.BigDecimal.ONE)).isZero();
        assertThat(points(new java.math.BigDecimal("1000000"), new java.math.BigDecimal("1000"))).isEqualTo(1_000_000_000L);
    }

    @Test void theReasonForNoPointsComesInASensibleOrder() {
        var one = java.math.BigDecimal.ONE;
        assertThat(earnSkip(true, one, true, true, true, true, true)).isNull();
        assertThat(earnSkip(false, one, true, true, true, true, true)).contains("not turned on");
        assertThat(earnSkip(true, null, true, true, true, true, true)).contains("No earn rate");
        assertThat(earnSkip(true, one, false, true, true, true, true)).contains("refund");
        assertThat(earnSkip(true, one, true, false, true, true, true)).contains("not completed");
        assertThat(earnSkip(true, one, true, true, false, true, true)).contains("no customer");
        assertThat(earnSkip(true, one, true, true, true, false, true)).contains("not an active");
        assertThat(earnSkip(true, one, true, true, true, true, false)).contains("consent");
        assertThat(earnKey(java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"))).isEqualTo("EARN:00000000-0000-0000-0000-000000000001");
    }

    @Test void theEarnRateIsOptionalButSensibleWhenGiven() {
        assertThat(earnRateProblem(null)).isNull();
        assertThat(earnRateProblem(new java.math.BigDecimal("0.25"))).isNull();
        assertThat(earnRateProblem(new java.math.BigDecimal("1000"))).isNull();
        assertThat(earnRateProblem(java.math.BigDecimal.ZERO)).contains("more than zero");
        assertThat(earnRateProblem(new java.math.BigDecimal("1000.01"))).contains("1000");
    }

    @Test void pointsFollowTheMoneyAndAFullRefundTakesEverythingBack() {
        var total = new java.math.BigDecimal("100");
        assertThat(reversal(173, 0, total, new java.math.BigDecimal("50"), 500)).isEqualTo(new Reversal(86, 0));      // 173 x 50% = 86.5 -> 86
        assertThat(reversal(173, 86, total, total, 500)).isEqualTo(new Reversal(87, 0));                              // the rest: 86 + 87 = 173
        assertThat(reversal(173, 0, total, total, 500)).isEqualTo(new Reversal(173, 0));
        assertThat(reversal(173, 0, total, new java.math.BigDecimal("150"), 500)).isEqualTo(new Reversal(173, 0));    // never more than earned
        assertThat(reversal(173, 173, total, total, 500)).isEqualTo(new Reversal(0, 0));                              // already all back
    }

    @Test void nothingToReverseWhenNothingWasEarnedOrRefunded() {
        var t = new java.math.BigDecimal("100");
        assertThat(reversal(0, 0, t, t, 10)).isEqualTo(new Reversal(0, 0));
        assertThat(reversal(50, 0, t, java.math.BigDecimal.ZERO, 10)).isEqualTo(new Reversal(0, 0));
        assertThat(reversal(50, 0, t, null, 10)).isEqualTo(new Reversal(0, 0));
        assertThat(reversal(50, 0, null, t, 10)).isEqualTo(new Reversal(0, 0));
    }

    @Test void aBalanceTooSmallToTakeFromIsReportedAsAShortfallNotHidden() {
        var t = new java.math.BigDecimal("100");
        assertThat(reversal(100, 0, t, t, 40)).isEqualTo(new Reversal(40, 60));
        assertThat(reversal(100, 0, t, t, 0)).isEqualTo(new Reversal(0, 100));
    }

    @Test void reversalKeysAreDistinctPerRefundAndPerVoid() {
        var a = java.util.UUID.fromString("00000000-0000-0000-0000-00000000000a");
        assertThat(reverseRefundKey(a)).isEqualTo("REVERSE:" + a);
        assertThat(reverseVoidKey(a)).isEqualTo("REVERSE:VOID:" + a).isNotEqualTo(reverseRefundKey(a));
    }

    @Test void theReportPeriodDefaultsToThirtyDaysAndRefusesNonsense() {
        assertThat(reportDays(null)).isEqualTo(30);
        assertThat(reportDays(90)).isEqualTo(90);
        assertThat(reportDaysProblem(null)).isNull();
        assertThat(reportDaysProblem(1)).isNull();
        assertThat(reportDaysProblem(366)).isNull();
        assertThat(reportDaysProblem(0)).contains("between 1 and 366");
        assertThat(reportDaysProblem(367)).contains("366");
    }

    @Test void reversedShareIsWholePercentRoundedDownAndNullWhenNothingEarned() {
        assertThat(reversedPercent(0, 0)).isNull();
        assertThat(reversedPercent(200, 50)).isEqualTo(25L);
        assertThat(reversedPercent(3, 1)).isEqualTo(33L);
        assertThat(reversedPercent(10, 25)).isEqualTo(100L);
        assertThat(reversedPercent(10, -5)).isZero();
    }
}
