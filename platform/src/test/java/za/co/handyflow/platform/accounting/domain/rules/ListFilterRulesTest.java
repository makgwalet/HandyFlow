package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accounting.domain.rules.ListFilterRules.*;

class ListFilterRulesTest {

    @Test void missingDatesBecomeBoundsThatMatchEverything() {
        assertEquals(MIN_DATE, fromOrMin(null));
        assertEquals(MAX_DATE, toOrMax(null));
        assertEquals(LocalDate.of(2026, 3, 1), fromOrMin(LocalDate.of(2026, 3, 1)));
        assertEquals(LocalDate.of(2026, 3, 31), toOrMax(LocalDate.of(2026, 3, 31)));
    }

    @Test void aFromAfterToIsRefusedButOneDayAndOpenEndsAreFine() {
        assertNotNull(dateProblem(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 3, 31)));
        assertNull(dateProblem(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31)));
        assertNull(dateProblem(null, LocalDate.of(2026, 3, 31)));
        assertNull(dateProblem(LocalDate.of(2026, 3, 31), null));
    }

    @Test void searchTextIsMatchedLiterallyAndCaseInsensitively() {
        assertEquals("%acme%", likePattern("  ACME "));
        assertEquals("%50!%%", likePattern("50%"));
        assertEquals("%a!_b%", likePattern("a_b"));
        assertEquals("%a!!b%", likePattern("a!b"));
    }

    @Test void blankSearchMatchesEverything() {
        assertEquals("%", likePattern(null));
        assertEquals("%", likePattern("   "));
    }

    @Test void journalStatusIsNormalisedOrRefused() {
        assertNull(journalStatus(null));
        assertNull(journalStatus("ALL"));
        assertNull(journalStatus(" "));
        assertEquals("POSTED", journalStatus("posted"));
        assertThrows(IllegalArgumentException.class, () -> journalStatus("DELETED"));
    }

    @Test void reconciledFilterMapsToThreeStates() {
        assertNull(reconciledFilter(null));
        assertNull(reconciledFilter("all"));
        assertEquals(Boolean.TRUE, reconciledFilter("reconciled"));
        assertEquals(Boolean.FALSE, reconciledFilter("UNRECONCILED"));
        assertThrows(IllegalArgumentException.class, () -> reconciledFilter("maybe"));
    }

    @Test void pageSizeHasADefaultAndACap() {
        assertEquals(DEFAULT_PAGE_SIZE, pageSize(0));
        assertEquals(DEFAULT_PAGE_SIZE, pageSize(-5));
        assertEquals(50, pageSize(50));
        assertEquals(MAX_PAGE_SIZE, pageSize(100000));
        assertEquals(0, pageIndex(-3));
        assertEquals(4, pageIndex(4));
    }
}
