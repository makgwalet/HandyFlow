package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.MethodologyEvidenceRules;

import static org.junit.jupiter.api.Assertions.*;

class MethodologyEvidenceRulesTest {
    private static String link(String status, boolean pinned, boolean item, boolean sameEng, boolean deleted, boolean already, int count) {
        return MethodologyEvidenceRules.linkProblem(status, pinned, item, sameEng, deleted, already, count);
    }

    @Test
    void aValidLinkHasNoProblem() { assertNull(link("FIELDWORK", true, true, true, false, false, 0)); }

    @Test
    void eachBadCaseIsRefused() {
        assertNotNull(link("CLOSED", true, true, true, false, false, 0));
        assertNotNull(link("FIELDWORK", false, true, true, false, false, 0));
        assertNotNull(link("FIELDWORK", true, false, true, false, false, 0));
        assertNotNull(link("FIELDWORK", true, true, false, false, false, 0));
        assertNotNull(link("FIELDWORK", true, true, true, true, false, 0));
        assertNotNull(link("FIELDWORK", true, true, true, false, true, 0));
        assertNotNull(link("FIELDWORK", true, true, true, false, false, MethodologyEvidenceRules.MAX_PER_REQUIREMENT));
        assertNull(link("FIELDWORK", true, true, true, false, false, MethodologyEvidenceRules.MAX_PER_REQUIREMENT - 1));
    }

    @Test
    void aClosedEngagementCannotBeUnlinked() {
        assertNotNull(MethodologyEvidenceRules.unlinkProblem("CLOSED"));
        assertNull(MethodologyEvidenceRules.unlinkProblem("REPORTING"));
    }

    @Test
    void eachBadStepLinkIsRefused() {
        assertNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", true, true, true, false, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("CLOSED", true, true, true, false, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", false, true, true, false, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", true, false, true, false, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", true, true, false, false, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", true, true, true, true, 0));
        assertNotNull(MethodologyEvidenceRules.stepLinkProblem("FIELDWORK", true, true, true, false, MethodologyEvidenceRules.MAX_PER_REQUIREMENT));
    }
}
