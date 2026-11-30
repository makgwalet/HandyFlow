package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class RecurringEditRulesTest {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z"), LATER = Instant.parse("2026-12-31T00:00:00Z");

    @Test void aCancelledScheduleCannotBeChanged() {
        assertNotNull(RecurringEditRules.statusProblem("CANCELLED"));
        assertNull(RecurringEditRules.statusProblem("ACTIVE"));
        assertNull(RecurringEditRules.statusProblem("PAUSED"));
    }

    @Test void detailsNeedATitleAndASensibleEndDate() {
        assertNull(RecurringEditRules.detailsProblem("Monthly fee", START, LATER, true, null, null));
        assertNull(RecurringEditRules.detailsProblem("Monthly fee", START, null, true, null, null));
        assertNotNull(RecurringEditRules.detailsProblem(" ", START, null, true, null, null));
        assertNotNull(RecurringEditRules.detailsProblem("x".repeat(256), START, null, true, null, null));
        assertNotNull(RecurringEditRules.detailsProblem("Fee", START, START, true, null, null));
        assertNotNull(RecurringEditRules.detailsProblem("Fee", LATER, START, true, null, null));
    }

    @Test void aWalkInClientNeedsANameAndAUsableEmail() {
        assertNotNull(RecurringEditRules.detailsProblem("Fee", START, null, false, "", null));
        assertNotNull(RecurringEditRules.detailsProblem("Fee", START, null, false, "Sam", "not-an-email"));
        assertNull(RecurringEditRules.detailsProblem("Fee", START, null, false, "Sam", ""));
        assertNull(RecurringEditRules.detailsProblem("Fee", START, null, false, "Sam", "sam@acme.test"));
        // a schedule for a customer does not care about walk-in fields
        assertNull(RecurringEditRules.detailsProblem("Fee", START, null, true, "", "junk"));
    }

    @Test void aLineNeedsWordsAQuantityAndAPrice() {
        assertNull(RecurringEditRules.lineProblem("Security", "month", new BigDecimal("1"), new BigDecimal("4000")));
        assertNull(RecurringEditRules.lineProblem("Free month", "month", BigDecimal.ONE, BigDecimal.ZERO));
        assertNotNull(RecurringEditRules.lineProblem("", "month", BigDecimal.ONE, BigDecimal.ONE));
        assertNotNull(RecurringEditRules.lineProblem("x", " ", BigDecimal.ONE, BigDecimal.ONE));
        assertNotNull(RecurringEditRules.lineProblem("x", "m", BigDecimal.ZERO, BigDecimal.ONE));
        assertNotNull(RecurringEditRules.lineProblem("x", "m", null, BigDecimal.ONE));
        assertNotNull(RecurringEditRules.lineProblem("x", "m", BigDecimal.ONE, new BigDecimal("-1")));
    }

    @Test void theLastLineCannotBeRemovedAndHourlyContractsHaveNoLines() {
        assertNotNull(RecurringEditRules.removeProblem(1));
        assertNotNull(RecurringEditRules.removeProblem(0));
        assertNull(RecurringEditRules.removeProblem(2));
        assertNotNull(RecurringEditRules.lineEditProblem(true));
        assertNull(RecurringEditRules.lineEditProblem(false));
    }
}
