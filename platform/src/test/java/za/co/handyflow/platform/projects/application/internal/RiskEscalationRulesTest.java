package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RiskEscalationRulesTest {

    @Test void announcesOnlyWhenWorse() {
        assertTrue(RiskEscalationRules.shouldNotify("RED", null));
        assertTrue(RiskEscalationRules.shouldNotify("AMBER", "GREEN"));
        assertTrue(RiskEscalationRules.shouldNotify("RED", "AMBER"));
        assertFalse(RiskEscalationRules.shouldNotify("RED", "RED"));
        assertFalse(RiskEscalationRules.shouldNotify("AMBER", "RED"));
        assertFalse(RiskEscalationRules.shouldNotify("GREEN", null));
        assertFalse(RiskEscalationRules.shouldNotify("AMBER", "AMBER"));
    }

    @Test void remembersLowerRatingsSoARiseIsAnnouncedAgain() {
        assertEquals("AMBER", RiskEscalationRules.remembered("AMBER", "RED"));
        assertEquals("GREEN", RiskEscalationRules.remembered("GREEN", "RED"));
        assertTrue(RiskEscalationRules.shouldNotify("RED", RiskEscalationRules.remembered("AMBER", "RED")));
        assertEquals("RED", RiskEscalationRules.remembered("RED", "AMBER"));
        assertEquals("RED", RiskEscalationRules.remembered("RED", "RED"));
    }
}
