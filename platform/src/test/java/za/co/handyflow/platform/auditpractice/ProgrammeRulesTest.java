package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ProgrammeRules;

import static org.junit.jupiter.api.Assertions.*;

class ProgrammeRulesTest {
    @Test
    void aProgrammeNeedsAPublishedVersionAndIsAddedOnce() {
        assertNull(ProgrammeRules.instantiateProblem("PLANNING", true, true, false));
        assertNotNull(ProgrammeRules.instantiateProblem("PLANNING", false, true, false));
        assertNotNull(ProgrammeRules.instantiateProblem("PLANNING", true, false, false));
        assertNotNull(ProgrammeRules.instantiateProblem("PLANNING", true, true, true));
        assertNotNull(ProgrammeRules.instantiateProblem("COMPLETED", true, true, false));
    }

    @Test
    void doneNeedsAConclusionAndNotApplicableNeedsAReason() {
        assertNull(ProgrammeRules.stepProblem("FIELDWORK", "IN_PROGRESS", null, null));
        assertNotNull(ProgrammeRules.stepProblem("FIELDWORK", "DONE", " ", null));
        assertNull(ProgrammeRules.stepProblem("FIELDWORK", "DONE", "No exceptions", null));
        assertNotNull(ProgrammeRules.stepProblem("FIELDWORK", "NOT_APPLICABLE", null, ""));
        assertNull(ProgrammeRules.stepProblem("FIELDWORK", "NOT_APPLICABLE", null, "No inventory held"));
        assertNotNull(ProgrammeRules.stepProblem("FIELDWORK", "WHATEVER", null, null));
        assertNotNull(ProgrammeRules.stepProblem("ARCHIVED", "IN_PROGRESS", null, null));
    }

}
