package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TasksSavedFilterRulesTest {

    @Test void nameIsTrimmedAndSqueezed() {
        assertEquals("My overdue jobs", TasksSavedFilterRules.cleanName("  My   overdue  jobs "));
    }

    @Test void blankOrTooLongOrOddNamesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.cleanName("   "));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.cleanName(null));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.cleanName("x".repeat(61)));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.cleanName("bad\u0007name"));
        assertEquals(60, TasksSavedFilterRules.cleanName("x".repeat(60)).length());
    }

    @Test void filtersMustBeASmallJsonObject() {
        assertEquals("{\"q\":\"a\"}", TasksSavedFilterRules.checkFilters(" {\"q\":\"a\"} "));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters("[1]"));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters("plain text"));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters("a}"));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters("{a"));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters(""));
        assertThrows(IllegalArgumentException.class, () -> TasksSavedFilterRules.checkFilters("{" + "x".repeat(2000) + "}"));
    }
}
