package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.QualityReviewRules;

import static org.junit.jupiter.api.Assertions.*;

class QualityReviewRulesTest {
    @Test
    void onlyTheReviewerRaisesAndClears() {
        assertNull(QualityReviewRules.raiseProblem(true, false, "Revenue judgement"));
        assertNotNull(QualityReviewRules.raiseProblem(false, false, "x"));
        assertNotNull(QualityReviewRules.raiseProblem(true, true, "x"));
        assertNotNull(QualityReviewRules.raiseProblem(true, false, " "));
        assertNull(QualityReviewRules.clearProblem(true, false, "ANSWERED"));
        assertNotNull(QualityReviewRules.clearProblem(false, false, "ANSWERED"));
        assertNotNull(QualityReviewRules.clearProblem(true, false, "OPEN"));
        assertNull(QualityReviewRules.reopenProblem(true, false, "ANSWERED"));
        assertNotNull(QualityReviewRules.reopenProblem(true, false, "CLEARED"));
    }

    @Test
    void theTeamAnswersNotTheReviewer() {
        assertNull(QualityReviewRules.answerProblem(false, false, "OPEN", "Considered"));
        assertNotNull(QualityReviewRules.answerProblem(true, false, "OPEN", "Considered"));
        assertNotNull(QualityReviewRules.answerProblem(false, false, "OPEN", ""));
        assertNotNull(QualityReviewRules.answerProblem(false, false, "CLEARED", "x"));
        assertNotNull(QualityReviewRules.answerProblem(false, true, "OPEN", "x"));
    }

    @Test
    void signOffNeedsEverythingClearedAndAScope() {
        assertNull(QualityReviewRules.signoffProblem(true, false, 0, "Read planning and the file"));
        assertNotNull(QualityReviewRules.signoffProblem(true, false, 2, "x"));
        assertNotNull(QualityReviewRules.signoffProblem(true, false, 0, " "));
        assertNotNull(QualityReviewRules.signoffProblem(false, false, 0, "x"));
        assertNotNull(QualityReviewRules.signoffProblem(true, true, 0, "x"));
    }
}
