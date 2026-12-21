package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TaxYearOutlookRulesTest {

    @Test
    void theWarningStartsOnThe1stOfFebruary() {
        assertThat(TaxYearOutlookRules.warnFrom(2028)).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 1, 31), true, false)).isFalse();
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 2, 1), true, false)).isTrue();
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 2, 28), true, false)).isTrue();
    }

    @Test
    void noWarningWhenNextYearIsReady() {
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 2, 15), true, true)).isFalse();
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2026, 12, 21), true, false)).isFalse();
    }

    @Test
    void aMissingCurrentYearAlwaysWarns() {
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2026, 12, 21), false, true)).isTrue();
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 3, 1), false, false)).isTrue();
    }

    @Test
    void afterTheNewYearStartsTheYearAfterIsTheNextOne() {
        // 1 March 2027 is in tax year 2028, so the next is 2029 and its warning starts 1 February 2028
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2027, 3, 1), true, false)).isFalse();
        assertThat(TaxYearOutlookRules.warn(LocalDate.of(2028, 2, 1), true, false)).isTrue();
    }

    @Test
    void countsDaysToTheNextYear() {
        assertThat(TaxYearOutlookRules.daysUntilNextStarts(LocalDate.of(2027, 2, 1))).isEqualTo(28L);
        assertThat(TaxYearOutlookRules.daysUntilNextStarts(LocalDate.of(2026, 12, 21))).isEqualTo(70L);
    }
}
