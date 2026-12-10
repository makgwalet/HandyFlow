package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ChecklistRules;

import static org.junit.jupiter.api.Assertions.*;

class ChecklistRulesTest {
    @Test
    void listsAndTextAreChecked() {
        assertNull(ChecklistRules.kindProblem("GOING_CONCERN"));
        assertNull(ChecklistRules.kindProblem("SUBSEQUENT_EVENTS"));
        assertNotNull(ChecklistRules.kindProblem("OTHER"));
        assertNotNull(ChecklistRules.kindProblem(null));
        assertNull(ChecklistRules.textProblem("Obtain the cash flow forecast"));
        assertNotNull(ChecklistRules.textProblem("  "));
    }

    @Test
    void resolvingNeedsANoteAndAnOpenItem() {
        assertNull(ChecklistRules.resolveProblem("OPEN", "DONE", "Forecast obtained"));
        assertNull(ChecklistRules.resolveProblem("OPEN", "NOT_NEEDED", "No borrowings"));
        assertNotNull(ChecklistRules.resolveProblem("OPEN", "DONE", " "));
        assertNotNull(ChecklistRules.resolveProblem("OPEN", "OPEN", "x"));
        assertNotNull(ChecklistRules.resolveProblem("DONE", "DONE", "x"));
    }

    @Test
    void reopeningNeedsAReasonAndAResolvedItem() {
        assertNull(ChecklistRules.reopenProblem("DONE", "New facts"));
        assertNotNull(ChecklistRules.reopenProblem("DONE", ""));
        assertNotNull(ChecklistRules.reopenProblem("OPEN", "x"));
        assertNull(ChecklistRules.editProblem("OPEN"));
        assertNotNull(ChecklistRules.editProblem("DONE"));
    }
}
