package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class SubmittalRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @Test void overdueOnlyWhileOpenAndPastDue() {
        assertEquals(3, SubmittalRules.daysOverdue("FOR_REVIEW", TODAY.minusDays(3), TODAY));
        assertEquals(0, SubmittalRules.daysOverdue("FOR_REVIEW", TODAY, TODAY));
        assertEquals(0, SubmittalRules.daysOverdue("FOR_REVIEW", TODAY.plusDays(2), TODAY));
        assertEquals(0, SubmittalRules.daysOverdue("APPROVED", TODAY.minusDays(9), TODAY));
        assertEquals(0, SubmittalRules.daysOverdue("VOIDED", TODAY.minusDays(9), TODAY));
        assertEquals(0, SubmittalRules.daysOverdue("CURRENT", null, TODAY));
        assertEquals(9, SubmittalRules.daysOverdue("CURRENT", TODAY.minusDays(9), TODAY));
    }

    @Test void openStatuses() {
        assertTrue(SubmittalRules.open("CURRENT"));
        assertTrue(SubmittalRules.open("FOR_REVIEW"));
        assertTrue(SubmittalRules.open("DRAFT"));
        assertFalse(SubmittalRules.open("REJECTED"));
        assertFalse(SubmittalRules.open(null));
    }

    @Test void ballValues() {
        assertNull(SubmittalRules.ballProblem(null));
        assertNull(SubmittalRules.ballProblem(" "));
        assertNull(SubmittalRules.ballProblem("DESIGNER"));
        assertNotNull(SubmittalRules.ballProblem("SOMEONE"));
        assertNull(SubmittalRules.clean(" "));
        assertEquals("CLIENT", SubmittalRules.clean(" CLIENT "));
    }
}
