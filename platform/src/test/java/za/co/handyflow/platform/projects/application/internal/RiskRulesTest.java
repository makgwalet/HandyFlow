package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RiskRulesTest {
    @Test void anOpenRiskCanBeMitigatedAcceptedOrClosed() {
        for (String a : new String[]{"MITIGATE", "ACCEPT", "CLOSE", "mitigate"}) assertNull(RiskRules.problem("OPEN", a), a);
    }

    @Test void aClosedRiskIsFinal() {
        for (String a : new String[]{"MITIGATE", "ACCEPT", "CLOSE"}) assertNotNull(RiskRules.problem("CLOSED", a), a);
        assertFalse(RiskRules.canEdit("CLOSED"));
        assertTrue(RiskRules.canEdit("OPEN"));
        assertTrue(RiskRules.canEdit("MITIGATED"));
    }

    @Test void doingTheSameThingTwiceIsRefused() {
        assertNotNull(RiskRules.problem("MITIGATED", "MITIGATE"));
        assertNotNull(RiskRules.problem("ACCEPTED", "ACCEPT"));
        assertNull(RiskRules.problem("MITIGATED", "CLOSE"));
    }

    @Test void unknownActionsAreRefused() {
        assertNotNull(RiskRules.problem("OPEN", "DELETE"));
        assertNotNull(RiskRules.problem("OPEN", null));
    }
}
