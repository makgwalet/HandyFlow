package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ManagementResponseRules;

import static org.junit.jupiter.api.Assertions.*;

class ManagementResponseRulesTest {
    @Test void acceptedNeedsAShortText() {
        assertNull(ManagementResponseRules.problem("ACCEPTED", "We will do this."));
        assertNotNull(ManagementResponseRules.problem("ACCEPTED", "ok"));
        assertNotNull(ManagementResponseRules.problem("ACCEPTED", "         "));
        assertNotNull(ManagementResponseRules.problem("ACCEPTED", null));
    }

    @Test void partlyAcceptingOrDisagreeingMustSayWhy() {
        for (String p : new String[]{"PARTLY_ACCEPTED", "DISAGREED"}) {
            assertNotNull(ManagementResponseRules.problem(p, "Not agreed."));
            assertNull(ManagementResponseRules.problem(p, "The control exists in another system."));
        }
    }

    @Test void noPositionKeepsOldCallersWorking() {
        assertNull(ManagementResponseRules.problem(null, "Management will address this by March."));
        assertNotNull(ManagementResponseRules.problem(null, "short"));
    }

    @Test void unknownPositionIsRefused() {
        assertNotNull(ManagementResponseRules.problem("MAYBE", "Management will address this by March."));
        assertNotNull(ManagementResponseRules.problem("accepted", "Management will address this by March."));
    }

    @Test void textLengthIsCapped() {
        assertNull(ManagementResponseRules.problem("ACCEPTED", "x".repeat(2000)));
        assertNotNull(ManagementResponseRules.problem("ACCEPTED", "x".repeat(2001)));
        assertNull(ManagementResponseRules.problem("ACCEPTED", "  " + "x".repeat(2000) + "  "));
    }

    @Test void aClosedFindingTakesNoResponse() {
        assertNotNull(ManagementResponseRules.findingProblem("CLOSED"));
        for (String s : new String[]{"OPEN", "IN_PROGRESS", "RESOLVED"}) assertNull(ManagementResponseRules.findingProblem(s));
    }

    @Test void labelsReadWell() {
        assertEquals("Accepted", ManagementResponseRules.label("ACCEPTED"));
        assertEquals("Partly accepted", ManagementResponseRules.label("PARTLY_ACCEPTED"));
        assertEquals("Disagreed", ManagementResponseRules.label("DISAGREED"));
        assertEquals("No position recorded", ManagementResponseRules.label(null));
    }
}
