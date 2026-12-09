package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.FluxRules;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class FluxRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aLineIsFlaggedByEitherThreshold() {
        assertTrue(FluxRules.flagged(d("-600"), d("-3.0"), null, d("500")));
        assertTrue(FluxRules.flagged(d("50"), d("25.0"), d("10"), null));
        assertFalse(FluxRules.flagged(d("50"), d("5.0"), d("10"), d("500")));
        assertTrue(FluxRules.flagged(d("500"), d("1.0"), d("10"), d("500")));
        assertTrue(FluxRules.flagged(d("5"), null, null, d("5")));
    }

    @Test
    void nothingIsFlaggedWithoutThresholdsOrAComparison() {
        assertFalse(FluxRules.flagged(d("999999"), d("999"), null, null));
        assertFalse(FluxRules.flagged(null, null, d("1"), d("1")));
        assertFalse(FluxRules.flagged(d("10"), null, d("1"), null));
    }

    @Test
    void checksSettingsAndExplanations() {
        assertNull(FluxRules.settingsProblem(null, null));
        assertNull(FluxRules.settingsProblem(d("10"), d("0")));
        assertNotNull(FluxRules.settingsProblem(d("-1"), null));
        assertNotNull(FluxRules.settingsProblem(null, d("-1")));
        assertNull(FluxRules.explanationProblem("New contract"));
        assertNotNull(FluxRules.explanationProblem(" "));
    }
}
