package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.WorkpaperRules;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WorkpaperRulesTest {
    private static final UUID PREP = UUID.randomUUID(), REV = UUID.randomUUID();

    private static String move(String from, String to, String body, String note, UUID actor, String role, int open, int uncleared) {
        return WorkpaperRules.moveProblem(from, to, body, note, actor, PREP, null, role, open, uncleared);
    }

    @Test
    void anyTeamMemberPreparesButNeedsContent() {
        assertNull(move("DRAFT", "PREPARED", "Work done", null, PREP, "ASSOCIATE", 0, 0));
        assertNotNull(move("DRAFT", "PREPARED", " ", null, PREP, "ASSOCIATE", 0, 0));
        assertNotNull(move("DRAFT", "PREPARED", "x", null, PREP, null, 0, 0));
    }

    @Test
    void theReviewerIsAnotherPersonWithAReviewingRole() {
        assertNull(move("PREPARED", "REVIEWED", "x", null, REV, "SENIOR", 0, 0));
        assertNotNull(move("PREPARED", "REVIEWED", "x", null, PREP, "SENIOR", 0, 0));
        assertNotNull(move("PREPARED", "REVIEWED", "x", null, REV, "ASSOCIATE", 0, 0));
        assertNotNull(move("PREPARED", "REVIEWED", "x", null, REV, "SENIOR", 1, 1));
        assertNull(move("PREPARED", "REVIEWED", "x", null, REV, "SENIOR", 0, 1));
    }

    @Test
    void lockingNeedsEveryNoteCleared_andALockedWorkpaperStays() {
        assertNull(move("REVIEWED", "LOCKED", "x", null, REV, "MANAGER", 0, 0));
        assertNotNull(move("REVIEWED", "LOCKED", "x", null, REV, "MANAGER", 0, 1));
        assertNotNull(move("REVIEWED", "LOCKED", "x", null, REV, "ASSOCIATE", 0, 0));
        assertEquals("A locked workpaper cannot be changed", move("LOCKED", "DRAFT", "x", "why", REV, "MANAGER", 0, 0));
        assertNotNull(move("DRAFT", "LOCKED", "x", null, REV, "MANAGER", 0, 0));
    }

    @Test
    void returningToTheDraftNeedsAReviewerAndTheReason() {
        assertNull(move("PREPARED", "DRAFT", "x", "Tie to ledger", REV, "SUPERVISOR", 0, 0));
        assertNotNull(move("PREPARED", "DRAFT", "x", " ", REV, "SUPERVISOR", 0, 0));
        assertNotNull(move("PREPARED", "DRAFT", "x", "why", REV, "ASSOCIATE", 0, 0));
    }

    @Test
    void onlyADraftIsEditedOrRemoved() {
        assertNull(WorkpaperRules.editProblem("DRAFT"));
        assertNotNull(WorkpaperRules.editProblem("PREPARED"));
        assertNull(WorkpaperRules.removeProblem("DRAFT", 0));
        assertNotNull(WorkpaperRules.removeProblem("DRAFT", 1));
        assertNotNull(WorkpaperRules.removeProblem("REVIEWED", 0));
    }

    @Test
    void reviewNotesAreRaisedAnsweredAndClearedByTheRightPeople() {
        assertNull(WorkpaperRules.raiseProblem("PREPARED", "Agree to TB", "MANAGER"));
        assertNotNull(WorkpaperRules.raiseProblem("DRAFT", "x", "MANAGER"));
        assertNotNull(WorkpaperRules.raiseProblem("PREPARED", "x", "ASSOCIATE"));
        assertNotNull(WorkpaperRules.raiseProblem("PREPARED", " ", "MANAGER"));
        assertNull(WorkpaperRules.respondProblem("OPEN", "Done", "ASSOCIATE"));
        assertNotNull(WorkpaperRules.respondProblem("ANSWERED", "Done", "ASSOCIATE"));
        assertNotNull(WorkpaperRules.respondProblem("OPEN", "", "ASSOCIATE"));
        assertNotNull(WorkpaperRules.respondProblem("OPEN", "Done", null));
        assertNull(WorkpaperRules.clearProblem("ANSWERED", REV, REV));
        assertNotNull(WorkpaperRules.clearProblem("ANSWERED", REV, PREP));
        assertNotNull(WorkpaperRules.clearProblem("OPEN", REV, REV));
    }

    @Test
    void workpapersChangeOnlyWhileTheWorkIsRunning() {
        assertNull(WorkpaperRules.openProblem("FIELDWORK"));
        assertNull(WorkpaperRules.openProblem("REPORTING"));
        assertNotNull(WorkpaperRules.openProblem("COMPLETED"));
        assertNotNull(WorkpaperRules.openProblem("ACCEPTED"));
    }
}
