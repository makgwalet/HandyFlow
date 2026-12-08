package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ControlTestRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ControlTestRulesTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    static String p(String status, String type, String result, LocalDate on, Integer sample, Integer exc, String notes) {
        return ControlTestRules.problem(status, type, result, on, sample, exc, notes, TODAY);
    }

    @Test
    void aValidEffectiveTestNeedsNoNotes() {
        assertNull(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, 25, 0, null));
        assertNull(p("ACTIVE", "DESIGN", "EFFECTIVE", TODAY.minusDays(3), null, null, null));
    }

    @Test
    void aRetiredControlCannotBeTested() {
        assertEquals("A retired control cannot be tested.", p("RETIRED", "OPERATING", "EFFECTIVE", TODAY, null, null, null));
    }

    @Test
    void typeResultAndDateAreChecked() {
        assertNotNull(p("ACTIVE", null, "EFFECTIVE", TODAY, null, null, null));
        assertNotNull(p("ACTIVE", "WALKTHROUGH", "EFFECTIVE", TODAY, null, null, null));
        assertNotNull(p("ACTIVE", "DESIGN", "GOOD", TODAY, null, null, null));
        assertNotNull(p("ACTIVE", "DESIGN", "EFFECTIVE", null, null, null, null));
        assertTrue(p("ACTIVE", "DESIGN", "EFFECTIVE", TODAY.plusDays(1), null, null, null).contains("future"));
    }

    @Test
    void sampleAndExceptionsAreWholeNonNegativeAndConsistent() {
        assertNotNull(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, -1, null, null));
        assertNotNull(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, 10, -1, null));
        assertTrue(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, 10, 11, null).contains("more exceptions"));
        assertNull(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, 10, 10, null));
    }

    @Test
    void aWeakResultNeedsNotes() {
        assertNotNull(p("ACTIVE", "OPERATING", "INEFFECTIVE", TODAY, 10, 4, null));
        assertNotNull(p("ACTIVE", "OPERATING", "PARTLY_EFFECTIVE", TODAY, 10, 2, "short"));
        assertNull(p("ACTIVE", "OPERATING", "INEFFECTIVE", TODAY, 10, 4, "Four of ten payments had no second approver"));
        assertNotNull(p("ACTIVE", "OPERATING", "EFFECTIVE", TODAY, 10, 0, "x".repeat(2001)));
    }

    @Test
    void statusIsCurrentUntilAYearHasPassed() {
        assertEquals("NEVER_TESTED", ControlTestRules.status(null, TODAY));
        assertEquals("CURRENT", ControlTestRules.status(TODAY.minusDays(365), TODAY));
        assertEquals("STALE", ControlTestRules.status(TODAY.minusDays(366), TODAY));
    }

    @Test
    void onlyEffectiveAndPartlyEffectiveShowAControlToWork() {
        assertTrue(ControlTestRules.shownToWork("EFFECTIVE"));
        assertTrue(ControlTestRules.shownToWork("PARTLY_EFFECTIVE"));
        assertFalse(ControlTestRules.shownToWork("INEFFECTIVE"));
        assertFalse(ControlTestRules.shownToWork(null));
    }
}
