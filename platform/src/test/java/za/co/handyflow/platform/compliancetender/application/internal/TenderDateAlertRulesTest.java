package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TenderDateAlertRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    private static List<TenderDateAlertRules.Alert> closing(long daysAhead) {
        return TenderDateAlertRules.alerts(TODAY, TODAY.plusDays(daysAhead), null, null);
    }

    @Test
    @DisplayName("closing dates warn at 7, 3, 1 and 0 days, and on no other day")
    void closing_milestonesOnly() {
        for (long d : new long[]{7, 3, 1, 0}) assertThat(closing(d)).hasSize(1);
        for (long d : new long[]{14, 8, 6, 5, 4, 2, 30}) assertThat(closing(d)).as("day %d", d).isEmpty();
    }

    @Test
    @DisplayName("a missed closing is flagged once, the day after, as critical; later days stay quiet")
    void closing_missed() {
        var missed = closing(-1);
        assertThat(missed).hasSize(1);
        assertThat(missed.get(0).critical()).isTrue();
        assertThat(missed.get(0).describe("TND-1 Roads")).isEqualTo("TND-1 Roads closed yesterday (2026-11-30) and was not submitted");
        assertThat(closing(-2)).isEmpty();
    }

    @Test
    void briefingAndInspection_warnAt3_1_0() {
        for (long d : new long[]{3, 1, 0}) {
            assertThat(TenderDateAlertRules.alerts(TODAY, null, TODAY.plusDays(d), null)).hasSize(1);
            assertThat(TenderDateAlertRules.alerts(TODAY, null, null, TODAY.plusDays(d))).hasSize(1);
        }
        assertThat(TenderDateAlertRules.alerts(TODAY, null, TODAY.plusDays(7), TODAY.plusDays(2))).isEmpty();
        assertThat(TenderDateAlertRules.alerts(TODAY, null, TODAY.minusDays(1), null)).isEmpty();
    }

    @Test
    @DisplayName("only the day itself is critical before closing; earlier warnings are ordinary")
    void critical_onlyOnTheDay() {
        assertThat(closing(7).get(0).critical()).isFalse();
        assertThat(closing(1).get(0).critical()).isFalse();
        assertThat(closing(0).get(0).critical()).isTrue();
    }

    @Test
    void describe_readsPlainly() {
        assertThat(closing(0).get(0).describe("TND-2 Bridge")).isEqualTo("TND-2 Bridge closes TODAY (2026-12-01)");
        assertThat(closing(1).get(0).describe("TND-2 Bridge")).isEqualTo("TND-2 Bridge closes tomorrow (2026-12-02)");
        assertThat(closing(7).get(0).describe("TND-2 Bridge")).isEqualTo("TND-2 Bridge closes in 7 days (2026-12-08)");
        assertThat(TenderDateAlertRules.alerts(TODAY, null, TODAY.plusDays(3), null).get(0).describe("TND-3 Dam")).isEqualTo("TND-3 Dam has its briefing in 3 days (2026-12-04)");
    }

    @Test
    void severalDatesOnOneTender_giveSeveralAlerts() {
        assertThat(TenderDateAlertRules.alerts(TODAY, TODAY.plusDays(3), TODAY.plusDays(3), TODAY.plusDays(1))).hasSize(3);
    }
}
