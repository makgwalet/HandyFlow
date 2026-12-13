package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SafetyRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @Test void typesAndSuggestion() {
        assertNull(SafetyRules.typeProblem("NEAR_MISS"));
        assertNotNull(SafetyRules.typeProblem("OTHER"));
        assertNotNull(SafetyRules.typeProblem(null));
        assertTrue(SafetyRules.reportableSuggested("FATALITY", 0));
        assertTrue(SafetyRules.reportableSuggested("LOST_TIME", 3));
        assertTrue(SafetyRules.reportableSuggested("MEDICAL", 2));
        assertFalse(SafetyRules.reportableSuggested("MEDICAL", 0));
        assertFalse(SafetyRules.reportableSuggested("NEAR_MISS", 0));
    }

    @Test void fields() {
        assertNull(SafetyRules.fieldsProblem("NEAR_MISS", 0, false, null));
        assertNull(SafetyRules.fieldsProblem("LOST_TIME", 4, true, "Sipho"));
        assertNotNull(SafetyRules.fieldsProblem("LOST_TIME", 4, true, " "));
        assertNotNull(SafetyRules.fieldsProblem("NEAR_MISS", -1, false, null));
        assertTrue(SafetyRules.involvesPerson("FIRST_AID"));
        assertFalse(SafetyRules.involvesPerson("DAMAGE"));
    }

    @Test void closing() {
        assertNull(SafetyRules.closeProblem("INVESTIGATING", "Guard removed", 0, false, null));
        assertNotNull(SafetyRules.closeProblem("CLOSED", "x", 0, false, null));
        assertNotNull(SafetyRules.closeProblem("OPEN", " ", 0, false, null));
        assertNotNull(SafetyRules.closeProblem("OPEN", "x", 2, false, null));
        assertNotNull(SafetyRules.closeProblem("OPEN", "x", 0, true, null));
        assertNull(SafetyRules.closeProblem("OPEN", "x", 0, true, TODAY));
    }

    @Test void daysSinceLostTime() {
        assertNull(SafetyRules.daysSinceLostTime(List.of(new SafetyRules.LostTime("NEAR_MISS", TODAY)), TODAY));
        assertEquals(10, SafetyRules.daysSinceLostTime(List.of(
                new SafetyRules.LostTime("LOST_TIME", TODAY.minusDays(40)), new SafetyRules.LostTime("FATALITY", TODAY.minusDays(10)),
                new SafetyRules.LostTime("MEDICAL", TODAY.minusDays(1))), TODAY));
        assertEquals(0, SafetyRules.daysSinceLostTime(List.of(new SafetyRules.LostTime("LOST_TIME", TODAY)), TODAY));
    }

    @Test void attendees() {
        assertEquals(List.of("Sipho Dlamini", "Thandi"), SafetyRules.attendeeNames("Sipho  Dlamini\nThandi, sipho dlamini;Thandi\n\n").subList(0, 2));
        assertEquals(3, SafetyRules.attendeeNames("A\nB\nC").size());
        assertTrue(SafetyRules.attendeeNames(null).isEmpty());
    }
}
