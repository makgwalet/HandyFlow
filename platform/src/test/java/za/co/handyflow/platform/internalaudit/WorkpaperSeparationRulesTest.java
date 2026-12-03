package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.WorkpaperSeparationRules;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WorkpaperSeparationRulesTest {
    static final UUID PREPARER = UUID.randomUUID(), REVIEWER = UUID.randomUUID(), OTHER = UUID.randomUUID();
    static final String REASON = "One-person internal audit team this quarter";

    @Test
    void preparingAndReopeningAreNeverRestricted() {
        assertTrue(WorkpaperSeparationRules.check("PREPARE", PREPARER, PREPARER, null, false, null).allowed());
        assertTrue(WorkpaperSeparationRules.check("REOPEN", PREPARER, PREPARER, REVIEWER, false, null).allowed());
    }

    @Test
    void someoneElseMayReview() {
        var d = WorkpaperSeparationRules.check("REVIEW", REVIEWER, PREPARER, null, false, null);
        assertTrue(d.allowed());
        assertFalse(d.waived());
    }

    @Test
    void thePreparerCannotReviewTheirOwnFile() {
        var d = WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, false, null);
        assertFalse(d.allowed());
        assertTrue(d.message().contains("prepared"));
    }

    @Test
    void neitherPreparerNorReviewerCanSignOff() {
        assertFalse(WorkpaperSeparationRules.check("SIGN_OFF", PREPARER, PREPARER, REVIEWER, false, null).allowed());
        var d = WorkpaperSeparationRules.check("SIGN_OFF", REVIEWER, PREPARER, REVIEWER, false, null);
        assertFalse(d.allowed());
        assertTrue(d.message().contains("reviewed"));
        assertTrue(WorkpaperSeparationRules.check("SIGN_OFF", OTHER, PREPARER, REVIEWER, false, null).allowed());
    }

    @Test
    void anAdministratorCanRecordAnExceptionWithAReason() {
        var d = WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, true, REASON);
        assertTrue(d.allowed());
        assertTrue(d.waived());
    }

    @Test
    void anExceptionNeedsAnAdministrator() {
        var d = WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, false, REASON);
        assertFalse(d.allowed());
        assertTrue(d.message().contains("administrator"));
    }

    @Test
    void anExceptionNeedsAReasonOfSensibleLength() {
        assertFalse(WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, true, "   ").allowed());
        assertFalse(WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, true, "too short").allowed());
        assertFalse(WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, true, "x".repeat(301)).allowed());
        assertTrue(WorkpaperSeparationRules.check("REVIEW", PREPARER, PREPARER, null, true, "x".repeat(300)).allowed());
    }

    @Test
    void aReasonDoesNotMakeAnOrdinaryStepAnException() {
        var d = WorkpaperSeparationRules.check("REVIEW", REVIEWER, PREPARER, null, true, REASON);
        assertTrue(d.allowed());
        assertFalse(d.waived());
    }
}
