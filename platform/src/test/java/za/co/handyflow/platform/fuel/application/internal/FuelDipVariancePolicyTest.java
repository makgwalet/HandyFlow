package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static za.co.handyflow.platform.fuel.application.internal.FuelDipVariancePolicy.Action.*;

class FuelDipVariancePolicyTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static FuelDipVariancePolicy.Action run(String shortfall, String book, String tl, String tp, String sl, String sp) {
        return FuelDipVariancePolicy.classify(d(shortfall), d(book), tl == null ? null : d(tl), tp == null ? null : d(tp), sl == null ? null : d(sl), sp == null ? null : d(sp));
    }

    @Test void nothingSetKeepsTheOldBehaviour() {
        assertEquals(ALERT_WITH_SMS, run("1", "10000", null, null, null, null));
    }

    @Test void insideTheLitresToleranceIsQuiet() {
        assertEquals(WITHIN_TOLERANCE, run("40", "10000", "50", null, null, null));
        assertEquals(WITHIN_TOLERANCE, run("50", "10000", "50", null, null, null));
    }

    @Test void insideThePercentToleranceIsQuiet() {
        assertEquals(WITHIN_TOLERANCE, run("45", "10000", null, "0.5", null, null)); // 0.5% of 10,000 = 50
        assertEquals(ALERT_WITH_SMS, run("60", "10000", null, "0.5", null, null));
    }

    @Test void insideEitherToleranceIsQuiet() {
        // 80 L is over 50 L but within 1% of 10,000 L
        assertEquals(WITHIN_TOLERANCE, run("80", "10000", "50", "1", null, null));
    }

    @Test void aSmallerShortfallAboveToleranceAlertsWithoutSms() {
        assertEquals(ALERT, run("100", "10000", "50", null, "300", null));
        assertEquals(ALERT_WITH_SMS, run("400", "10000", "50", null, "300", null));
    }

    @Test void smsLimitInPercentOrLitresUsesWhicheverIsExceeded() {
        assertEquals(ALERT, run("100", "10000", "50", null, "300", "2"));
        assertEquals(ALERT_WITH_SMS, run("250", "10000", "50", null, "300", "2")); // 2% of 10,000 = 200, exceeded
    }

    @Test void aBookOfZeroHasNoPercentage() {
        assertEquals(ALERT_WITH_SMS, run("5", "0", null, "1", null, null));
    }

    @Test void noShortfallIsNeverAnAlert() {
        assertEquals(WITHIN_TOLERANCE, FuelDipVariancePolicy.classify(BigDecimal.ZERO, d("100"), null, null, null, null));
    }
}
