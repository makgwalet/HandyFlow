package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosOfflineRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void codeIsTwoToEightLettersOrDigitsAndUpperCased() {
        assertThat(PosOfflineRules.normaliseCode(" ab1 ")).isEqualTo("AB1");
        assertThat(PosOfflineRules.normaliseCode("ABCDEFGH")).isEqualTo("ABCDEFGH");
        for (String bad : new String[]{null, "", "A", "ABCDEFGHI", "A-B", "A B", "été"}) assertThat(PosOfflineRules.normaliseCode(bad)).isNull();
    }

    @Test void deviceIdMustLookLikeATillId() {
        assertThat(PosOfflineRules.normaliseDeviceId(" till-0123456789abcdef ")).isEqualTo("till-0123456789abcdef");
        for (String bad : new String[]{null, "", "short", "has space in it", "x".repeat(41), "till/../x"}) assertThat(PosOfflineRules.normaliseDeviceId(bad)).isNull();
    }

    @Test void nameAndReasonHaveLimits() {
        assertThat(PosOfflineRules.normaliseName("  Front till ")).isEqualTo("Front till");
        assertThat(PosOfflineRules.normaliseName(" ")).isNull();
        assertThat(PosOfflineRules.normaliseName("x".repeat(101))).isNull();
        assertThat(PosOfflineRules.normaliseReason("lost")).isEqualTo("lost");
        assertThat(PosOfflineRules.normaliseReason("x".repeat(201))).isNull();
        assertThat(PosOfflineRules.normaliseReason(null)).isNull();
    }

    @Test void switchingOnNeedsAllFourLimits() {
        assertThat(PosOfflineRules.settingsProblem(true, d("500"), d("2000"), 20, 48, null, null)).isNull();
        assertThat(PosOfflineRules.settingsProblem(true, null, d("2000"), 20, 48, null, null)).contains("all four limits");
        assertThat(PosOfflineRules.settingsProblem(true, d("500"), null, 20, 48, null, null)).contains("all four limits");
        assertThat(PosOfflineRules.settingsProblem(true, d("500"), d("2000"), null, 48, null, null)).contains("all four limits");
        assertThat(PosOfflineRules.settingsProblem(true, d("500"), d("2000"), 20, null, null, null)).contains("all four limits");
    }

    @Test void offWithNothingSetIsFineAndPartialNumbersAreKept() {
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, null, null, null)).isNull();
        assertThat(PosOfflineRules.settingsProblem(false, d("500"), null, null, null, null, null)).isNull();
    }

    @Test void numbersMustBeSensible() {
        assertThat(PosOfflineRules.settingsProblem(false, d("0"), null, null, null, null, null)).contains("above zero");
        assertThat(PosOfflineRules.settingsProblem(false, null, d("-1"), null, null, null, null)).contains("above zero");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, 0, null, null, null)).contains("at least 1");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, 0, null, null)).contains("at least 1 hour");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, null, null, 0)).contains("at least 1 minute");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, null, d("100.01"), null)).contains("0 and 100");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, null, d("-0.01"), null)).contains("0 and 100");
        assertThat(PosOfflineRules.settingsProblem(false, null, null, null, null, d("0"), null)).isNull();
    }

    @Test void oneSaleCannotBeAllowedToExceedTheWholeAmount() {
        assertThat(PosOfflineRules.settingsProblem(false, d("3000"), d("2000"), null, null, null, null)).contains("more than the whole");
        assertThat(PosOfflineRules.settingsProblem(false, d("2000"), d("2000"), null, null, null, null)).isNull();
    }

    @Test void readyOnlyWhenOnAndComplete() {
        assertThat(PosOfflineRules.ready(true, d("1"), d("2"), 1, 1)).isTrue();
        assertThat(PosOfflineRules.ready(false, d("1"), d("2"), 1, 1)).isFalse();
        assertThat(PosOfflineRules.ready(true, d("1"), d("2"), 1, null)).isFalse();
    }
}
