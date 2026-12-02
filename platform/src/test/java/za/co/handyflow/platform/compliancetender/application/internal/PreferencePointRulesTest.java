package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PreferencePointRulesTest {

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test
    @DisplayName("the system follows the value: 80/20 up to R50 million, 90/10 above; the 2022 Regulations have no R30 000 floor")
    void systemFor_thresholds() {
        assertThat(PreferencePointRules.systemFor(bd("29999.99"))).isEqualTo("80/20");
        assertThat(PreferencePointRules.systemFor(bd("0"))).isNull();
        assertThat(PreferencePointRules.systemFor(bd("30000"))).isEqualTo("80/20");
        assertThat(PreferencePointRules.systemFor(bd("50000000"))).isEqualTo("80/20");
        assertThat(PreferencePointRules.systemFor(bd("50000000.01"))).isEqualTo("90/10");
        assertThat(PreferencePointRules.systemFor(null)).isNull();
    }

    @Test
    @DisplayName("the 2017 level tables: 80/20 is 20,18,14,12,8,6,4,2 and 90/10 is 10,9,6,5,4,3,2,1 (not half the 80/20 figures)")
    void bbbeePoints_tables() {
        int[] twenty = {0, 20, 18, 14, 12, 8, 6, 4, 2};
        int[] ten = {0, 10, 9, 6, 5, 4, 3, 2, 1};
        for (int level = 1; level <= 8; level++) {
            assertThat(PreferencePointRules.bbbeePoints("80/20", level)).isEqualByComparingTo(BigDecimal.valueOf(twenty[level]));
            assertThat(PreferencePointRules.bbbeePoints("90/10", level)).isEqualByComparingTo(BigDecimal.valueOf(ten[level]));
        }
        assertThat(PreferencePointRules.bbbeePoints("80/20", 0)).isEqualByComparingTo("0");
        assertThat(PreferencePointRules.bbbeePoints("80/20", 9)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("the lowest price scores full price points; a price 10% above scores 10% fewer points, 80/20")
    void pricePoints_80_20() {
        assertThat(PreferencePointRules.pricePoints("80/20", bd("1000000"), bd("1000000"))).isEqualByComparingTo("80.00");
        assertThat(PreferencePointRules.pricePoints("80/20", bd("1100000"), bd("1000000"))).isEqualByComparingTo("72.00");
    }

    @Test
    void pricePoints_90_10_and_neverBelowZero() {
        assertThat(PreferencePointRules.pricePoints("90/10", bd("1100000"), bd("1000000"))).isEqualByComparingTo("81.00");
        assertThat(PreferencePointRules.pricePoints("80/20", bd("2500000"), bd("1000000"))).isEqualByComparingTo("0.00");
    }

    @Test
    void pricePoints_rejectsZeroOrMissingPrices() {
        assertThatThrownBy(() -> PreferencePointRules.pricePoints("80/20", bd("0"), bd("1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PreferencePointRules.pricePoints("80/20", bd("1"), null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void score_addsPriceAndPreferencePoints() {
        var s = PreferencePointRules.score("80/20", bd("1100000"), bd("1000000"), bd("18"));
        assertThat(s.pricePoints()).isEqualByComparingTo("72.00");
        assertThat(s.total()).isEqualByComparingTo("90.00");
    }

    @Test
    void score_refusesPreferencePointsOutsideTheSystem() {
        assertThatThrownBy(() -> PreferencePointRules.score("90/10", bd("1"), bd("1"), bd("11"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PreferencePointRules.score("80/20", bd("1"), bd("1"), bd("-1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a level 1 bidder can be 25% dearer than a non-compliant rival and still tie on 80/20 (20 points / 80)")
    void highestWinningPriceRatio() {
        assertThat(PreferencePointRules.highestWinningPriceRatio("80/20", bd("20"), bd("0"))).isEqualByComparingTo("0.25");
        assertThat(PreferencePointRules.highestWinningPriceRatio("80/20", bd("8"), bd("12"))).isNegative();
    }
}
