package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.domain.model.TaxClassRules.TaxClass;

class TaxClassRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final BigDecimal STD = d("15.00");

    @Test
    void noRateMeansTheStandardRate() {
        var r = TaxClassRules.resolve(null, false, STD, null);
        assertThat(r.taxClass()).isEqualTo(TaxClass.STANDARD);
        assertThat(r.rate()).isEqualTo(d("15.00"));
        assertThat(r.exempt()).isFalse();
    }

    @Test
    void zeroIsZeroRatedAndExemptIsExemptAtZero() {
        assertThat(TaxClassRules.resolve(d("0"), false, STD, null).taxClass()).isEqualTo(TaxClass.ZERO_RATED);
        var e = TaxClassRules.resolve(d("15"), true, STD, null);
        assertThat(e.taxClass()).isEqualTo(TaxClass.EXEMPT);
        assertThat(e.rate()).isEqualTo(d("0.00"));
        assertThat(e.exempt()).isTrue();
    }

    @Test
    void anyOtherRateIsRefusedForANewItem() {
        assertThatThrownBy(() -> TaxClassRules.resolve(d("14"), false, STD, null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tax class");
        assertThatThrownBy(() -> TaxClassRules.resolve(d("99"), false, STD, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anOldItemMayKeepItsOddRateButNotChangeToAnother() {
        assertThat(TaxClassRules.resolve(d("14.00"), false, STD, d("14.00")).rate()).isEqualTo(d("14.00"));
        assertThatThrownBy(() -> TaxClassRules.resolve(d("13"), false, STD, d("14.00"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnknownStandardRateKeepsTheOldBehaviour() {
        assertThat(TaxClassRules.resolve(d("14"), false, null, null).rate()).isEqualTo(d("14.00"));
        assertThat(TaxClassRules.resolve(null, false, null, null).taxClass()).isEqualTo(TaxClass.ZERO_RATED);
    }

    @Test
    void classIsReadFromTheStoredColumns() {
        assertThat(TaxClassRules.classOf(d("15"), false)).isEqualTo(TaxClass.STANDARD);
        assertThat(TaxClassRules.classOf(d("0"), false)).isEqualTo(TaxClass.ZERO_RATED);
        assertThat(TaxClassRules.classOf(d("0"), true)).isEqualTo(TaxClass.EXEMPT);
        assertThat(TaxClassRules.classOf(null, false)).isEqualTo(TaxClass.STANDARD);
    }
}
