package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ExternalShareRules;

import static org.junit.jupiter.api.Assertions.*;

class ExternalShareRulesTest {
    @Test void noEngagementChosenIsTheOlderGeneralShare() { assertNull(ExternalShareRules.engagementProblem(false, null)); }
    @Test void anEngagementThatIsNotThisBusinessesIsRefused() { assertNotNull(ExternalShareRules.engagementProblem(true, null)); }
    @Test void plannedAndActiveAreAccepted() {
        assertNull(ExternalShareRules.engagementProblem(true, "PLANNED"));
        assertNull(ExternalShareRules.engagementProblem(true, "ACTIVE"));
    }
    @Test void endedEngagementsAreRefused() {
        assertTrue(ExternalShareRules.engagementProblem(true, "COMPLETED").contains("ended"));
        assertTrue(ExternalShareRules.engagementProblem(true, "ARCHIVED").contains("ended"));
    }
}
