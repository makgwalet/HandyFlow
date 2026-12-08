package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.earthmoving.domain.model.MeterRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

/** E4: a typing slip on a meter must not raise service alerts or inflate kilometre charges. */
class MeterPlausibilityTest {
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static BigDecimal n(String v) { return new BigDecimal(v); }

    @Test void aTypoThatAddsElevenThousandHoursIsRefused() {
        String problem = MeterRules.implausibleJump("HOURS", n("1245"), n("12450"), NOW.minus(10, ChronoUnit.HOURS), NOW);
        assertNotNull(problem);
        assertTrue(problem.contains("typing slip"));
    }

    @Test void aNormalShiftOfHoursIsAccepted() {
        assertNull(MeterRules.implausibleJump("HOURS", n("1245"), n("1253.5"), NOW.minus(10, ChronoUnit.HOURS), NOW));
    }

    @Test void anHourMeterCannotCountMoreHoursThanTheClockHas() {
        assertNotNull(MeterRules.implausibleJump("HOURS", n("100"), n("140"), NOW.minus(24, ChronoUnit.HOURS), NOW));
        assertNull(MeterRules.implausibleJump("HOURS", n("100"), n("124"), NOW.minus(24, ChronoUnit.HOURS), NOW));
    }

    @Test void aLongGapAllowsALargeRise() {
        assertNull(MeterRules.implausibleJump("HOURS", n("100"), n("900"), NOW.minus(60, ChronoUnit.DAYS), NOW));
    }

    @Test void kilometresAreCappedAtAnAverageSpeed() {
        assertNull(MeterRules.implausibleJump("KILOMETRES", n("50000"), n("50900"), NOW.minus(10, ChronoUnit.HOURS), NOW));
        assertNotNull(MeterRules.implausibleJump("KILOMETRES", n("50000"), n("95000"), NOW.minus(10, ChronoUnit.HOURS), NOW));
    }

    @Test void noPreviousReadingMeansNothingToCompareWith() {
        assertNull(MeterRules.implausibleJump("HOURS", null, n("500"), NOW.minus(1, ChronoUnit.HOURS), NOW));
        assertNull(MeterRules.implausibleJump("HOURS", n("100"), n("500"), null, NOW));
    }

    @Test void aReadingThatDoesNotRiseIsNotThisRulesBusiness() {
        assertNull(MeterRules.implausibleJump("HOURS", n("100"), n("100"), NOW.minus(1, ChronoUnit.HOURS), NOW));
    }
}
