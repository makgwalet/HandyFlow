package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.RiskRegisterRules;

import static org.junit.jupiter.api.Assertions.*;

class RiskRegisterRulesTest {
    @Test void scalesAreOneToFive() {
        assertNull(RiskRegisterRules.scaleProblem("Likelihood", 1));
        assertNull(RiskRegisterRules.scaleProblem("Likelihood", 5));
        assertNotNull(RiskRegisterRules.scaleProblem("Likelihood", 0));
        assertNotNull(RiskRegisterRules.scaleProblem("Impact", 6));
        assertNotNull(RiskRegisterRules.scaleProblem("Impact", null));
    }

    @Test void ratingBands() {
        assertEquals("LOW", RiskRegisterRules.rating(1));
        assertEquals("LOW", RiskRegisterRules.rating(4));
        assertEquals("MEDIUM", RiskRegisterRules.rating(5));
        assertEquals("MEDIUM", RiskRegisterRules.rating(9));
        assertEquals("HIGH", RiskRegisterRules.rating(10));
        assertEquals("HIGH", RiskRegisterRules.rating(16));
        assertEquals("CRITICAL", RiskRegisterRules.rating(17));
        assertEquals("CRITICAL", RiskRegisterRules.rating(25));
        assertEquals(12, RiskRegisterRules.score(3, 4));
    }

    @Test void residualIsBothOrNeither() {
        assertNull(RiskRegisterRules.riskScoreProblem(3, 3, null, null));
        assertNull(RiskRegisterRules.riskScoreProblem(3, 3, 2, 2));
        assertNotNull(RiskRegisterRules.riskScoreProblem(3, 3, 2, null));
        assertNotNull(RiskRegisterRules.riskScoreProblem(3, 3, null, 2));
    }

    @Test void residualCannotExceedInherent() {
        assertNull(RiskRegisterRules.riskScoreProblem(3, 3, 3, 3));
        assertNotNull(RiskRegisterRules.riskScoreProblem(3, 3, 4, 3));
        assertNotNull(RiskRegisterRules.riskScoreProblem(2, 2, 5, 1));
    }

    @Test void badInherentScoresAreRefusedFirst() {
        assertNotNull(RiskRegisterRules.riskScoreProblem(0, 3, null, null));
        assertNotNull(RiskRegisterRules.riskScoreProblem(3, null, null, null));
        assertNotNull(RiskRegisterRules.riskScoreProblem(3, 3, 6, 1));
    }

    @Test void choicesAreChecked() {
        assertNull(RiskRegisterRules.choiceProblem("Category", RiskRegisterRules.RISK_CATEGORIES, null));
        assertNull(RiskRegisterRules.choiceProblem("Category", RiskRegisterRules.RISK_CATEGORIES, "FRAUD"));
        assertNotNull(RiskRegisterRules.choiceProblem("Category", RiskRegisterRules.RISK_CATEGORIES, "fraud"));
        assertNull(RiskRegisterRules.choiceProblem("Frequency", RiskRegisterRules.CONTROL_FREQUENCIES, "QUARTERLY"));
        assertNotNull(RiskRegisterRules.choiceProblem("Coverage", RiskRegisterRules.COVERAGES, "HALF"));
    }

    @Test void highOpenRiskWithoutActiveControlIsUnmitigated() {
        assertTrue(RiskRegisterRules.unmitigated(10, "OPEN", 0));
        assertTrue(RiskRegisterRules.unmitigated(25, "OPEN", 0));
        assertFalse(RiskRegisterRules.unmitigated(9, "OPEN", 0));
        assertFalse(RiskRegisterRules.unmitigated(16, "OPEN", 1));
        assertFalse(RiskRegisterRules.unmitigated(16, "ACCEPTED", 0));
        assertFalse(RiskRegisterRules.unmitigated(16, "CLOSED", 0));
    }
}
