package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.CommitteeResponseRules;

import static org.junit.jupiter.api.Assertions.*;

class CommitteeResponseRulesTest {
    @Test
    void aCancelledMeetingOrAReportOutsideThePackTakesNoResponse() {
        assertNotNull(CommitteeResponseRules.openProblem("CANCELLED", true));
        assertNotNull(CommitteeResponseRules.openProblem("PLANNED", false));
        assertNull(CommitteeResponseRules.openProblem("PLANNED", true));
        assertNull(CommitteeResponseRules.openProblem("HELD", true));
    }

    @Test
    void aMemberAcknowledgesEachReportOnce() {
        assertNotNull(CommitteeResponseRules.acknowledgeProblem(true, null));
        assertNull(CommitteeResponseRules.acknowledgeProblem(false, null));
        assertNull(CommitteeResponseRules.acknowledgeProblem(false, "Noted, thank you."));
        assertNotNull(CommitteeResponseRules.acknowledgeProblem(false, "x".repeat(501)));
    }

    @Test
    void aQuestionNeedsRealText() {
        assertNotNull(CommitteeResponseRules.questionProblem(null));
        assertNotNull(CommitteeResponseRules.questionProblem("why?"));
        assertNull(CommitteeResponseRules.questionProblem("Why was the stock count not observed?"));
        assertNotNull(CommitteeResponseRules.questionProblem("x".repeat(1001)));
    }

    @Test
    void onlyAnOpenQuestionCanBeAnsweredAndOnlyOnce() {
        assertNotNull(CommitteeResponseRules.answerProblem("ACKNOWLEDGED", false, "A long enough answer."));
        assertNotNull(CommitteeResponseRules.answerProblem("QUESTION", true, "A long enough answer."));
        assertNotNull(CommitteeResponseRules.answerProblem("QUESTION", false, "short"));
        assertNull(CommitteeResponseRules.answerProblem("QUESTION", false, "It was observed on 3 March."));
    }

    @Test
    void countsReportsStillToAcknowledge() {
        assertEquals(2, CommitteeResponseRules.unacknowledged(5, 3));
        assertEquals(0, CommitteeResponseRules.unacknowledged(2, 4));
    }
}
