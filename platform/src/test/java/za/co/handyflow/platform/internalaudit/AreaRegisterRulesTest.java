package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AreaRegisterRules;
import za.co.handyflow.platform.internalaudit.application.internal.RiskRegisterRules;

import static org.junit.jupiter.api.Assertions.*;

class AreaRegisterRulesTest {
    @Test
    void higherPicksTheMoreSevereAndTreatsNullAsLowest() {
        assertEquals("HIGH", AreaRegisterRules.higher("MEDIUM", "HIGH"));
        assertEquals("HIGH", AreaRegisterRules.higher("HIGH", "LOW"));
        assertEquals("LOW", AreaRegisterRules.higher(null, "LOW"));
        assertNull(AreaRegisterRules.higher(null, null));
    }

    @Test
    void aRiskContributesItsResidualRatingWhenItHasOne() {
        assertEquals("LOW", AreaRegisterRules.contribution("CRITICAL", "LOW"));
        assertEquals("CRITICAL", AreaRegisterRules.contribution("CRITICAL", null));
    }

    @Test
    void theAreaIsFlaggedOnlyWhenTheRegisterRatesItAboveTheAssessment() {
        assertTrue(AreaRegisterRules.registerHigher("HIGH", "MEDIUM"));
        assertTrue(AreaRegisterRules.registerHigher("LOW", null));
        assertFalse(AreaRegisterRules.registerHigher("HIGH", "HIGH"));
        assertFalse(AreaRegisterRules.registerHigher("MEDIUM", "CRITICAL"));
        assertFalse(AreaRegisterRules.registerHigher(null, "LOW"));
        assertFalse(AreaRegisterRules.registerHigher(null, null));
    }

    @Test
    void controlsAreUnprovenWhenActiveControlsExistButNoneShownToWork() {
        assertTrue(RiskRegisterRules.controlsUnproven(12, "OPEN", 2, 0));
        assertFalse(RiskRegisterRules.controlsUnproven(12, "OPEN", 2, 1));
        assertFalse(RiskRegisterRules.controlsUnproven(12, "OPEN", 0, 0));
        assertFalse(RiskRegisterRules.controlsUnproven(9, "OPEN", 2, 0));
        assertFalse(RiskRegisterRules.controlsUnproven(12, "CLOSED", 2, 0));
    }
}
