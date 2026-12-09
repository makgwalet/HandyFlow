package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class BkWorkRulesFilesTest {
    @Test void filesSentFromThePortalCountAsAnAnswer() {
        assertNull(BkWorkRules.answerProblem("OPEN", null, null, 1));
        assertNotNull(BkWorkRules.answerProblem("OPEN", null, null, 0));
        assertNotNull(BkWorkRules.answerProblem("CLOSED", null, null, 2));
        assertNotNull(BkWorkRules.answerProblem("ANSWERED", " ", null, 3));
    }
    @Test void theOldThreeArgumentFormStillWorks() {
        assertNull(BkWorkRules.answerProblem("OPEN", "It was rent", null));
        assertNotNull(BkWorkRules.answerProblem("OPEN", " ", null));
    }
}
