package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.GroupComponentRules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GroupComponentRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final UUID GROUP = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @Test
    void aComponentIsTheFirmsOwnEngagementOrAnOutsideAuditor() {
        assertNull(GroupComponentRules.bodyProblem("Sub A", "INTERNAL", OTHER, GROUP, null, "FULL_SCOPE", null));
        assertNull(GroupComponentRules.bodyProblem("Sub B", "EXTERNAL", null, GROUP, "Other LLP", "SPECIFIED_PROCEDURES", new BigDecimal("5000")));
        assertNotNull(GroupComponentRules.bodyProblem("Sub A", "INTERNAL", null, GROUP, null, "FULL_SCOPE", null));
        assertNotNull(GroupComponentRules.bodyProblem("Sub A", "INTERNAL", GROUP, GROUP, null, "FULL_SCOPE", null));
        assertNotNull(GroupComponentRules.bodyProblem("Sub B", "EXTERNAL", null, GROUP, " ", "FULL_SCOPE", null));
        assertNotNull(GroupComponentRules.bodyProblem(" ", "EXTERNAL", null, GROUP, "X", "FULL_SCOPE", null));
        assertNotNull(GroupComponentRules.bodyProblem("S", "OTHER", null, GROUP, "X", "FULL_SCOPE", null));
        assertNotNull(GroupComponentRules.bodyProblem("S", "EXTERNAL", null, GROUP, "X", "SOMETHING", null));
        assertNotNull(GroupComponentRules.bodyProblem("S", "EXTERNAL", null, GROUP, "X", "FULL_SCOPE", new BigDecimal("-1")));
    }

    @Test
    void onlyAnUninstructedActiveComponentCanBeEdited() {
        assertNull(GroupComponentRules.editProblem("ACTIVE", null));
        assertNotNull(GroupComponentRules.editProblem("ACTIVE", TODAY));
        assertNotNull(GroupComponentRules.editProblem("WITHDRAWN", null));
    }

    @Test
    void instructingNeedsTextAndADate() {
        assertNull(GroupComponentRules.instructProblem("ACTIVE", null, "Perform the procedures", TODAY, TODAY));
        assertNotNull(GroupComponentRules.instructProblem("ACTIVE", TODAY, "x", TODAY, TODAY));
        assertNotNull(GroupComponentRules.instructProblem("ACTIVE", null, " ", TODAY, TODAY));
        assertNotNull(GroupComponentRules.instructProblem("ACTIVE", null, "x", null, TODAY));
        assertNotNull(GroupComponentRules.instructProblem("ACTIVE", null, "x", TODAY.plusDays(1), TODAY));
        assertNotNull(GroupComponentRules.instructProblem("WITHDRAWN", null, "x", TODAY, TODAY));
    }

    @Test
    void aResponseFollowsTheInstructionOnce() {
        LocalDate sent = TODAY.minusDays(10);
        assertNull(GroupComponentRules.responseProblem("ACTIVE", sent, null, TODAY, "Pack received", TODAY));
        assertNotNull(GroupComponentRules.responseProblem("ACTIVE", null, null, TODAY, "x", TODAY));
        assertNotNull(GroupComponentRules.responseProblem("ACTIVE", sent, TODAY, TODAY, "x", TODAY));
        assertNotNull(GroupComponentRules.responseProblem("ACTIVE", sent, null, TODAY, " ", TODAY));
        assertNotNull(GroupComponentRules.responseProblem("ACTIVE", sent, null, sent.minusDays(1), "x", TODAY));
        assertNotNull(GroupComponentRules.responseProblem("ACTIVE", sent, null, TODAY.plusDays(1), "x", TODAY));
    }

    @Test
    void withdrawingNeedsAReason() {
        assertNull(GroupComponentRules.withdrawProblem("ACTIVE", "Out of scope"));
        assertNotNull(GroupComponentRules.withdrawProblem("ACTIVE", ""));
        assertNotNull(GroupComponentRules.withdrawProblem("WITHDRAWN", "x"));
    }
}
