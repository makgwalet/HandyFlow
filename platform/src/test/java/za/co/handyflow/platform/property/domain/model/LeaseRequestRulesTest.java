package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LeaseRequestRulesTest {

    private final SaCalendar cal = SaCalendar.standard();
    private final LocalDate today = LocalDate.of(2027, 3, 1);   // a Monday

    @Test void terminationNeedsTwentyBusinessDays() {
        LocalDate earliest = cal.plus(today, 20);
        assertNull(LeaseRequestRules.problem("TERMINATION", earliest, today, null, null, cal));
        assertNotNull(LeaseRequestRules.problem("TERMINATION", earliest.minusDays(1), today, null, null, cal));
    }

    @Test void renewalMustBeAfterTheCurrentEnd() {
        LocalDate end = LocalDate.of(2027, 6, 30);
        assertNotNull(LeaseRequestRules.problem("RENEWAL", end, today, end, null, cal));
        assertNull(LeaseRequestRules.problem("RENEWAL", end.plusMonths(12), today, end, null, cal));
        assertNull(LeaseRequestRules.problem("RENEWAL", today.plusMonths(6), today, null, null, cal));   // month to month: no end date yet
    }

    @Test void renewalCannotBePastOrFarAway() {
        assertNotNull(LeaseRequestRules.problem("RENEWAL", today, today, null, null, cal));
        assertNotNull(LeaseRequestRules.problem("RENEWAL", today.plusYears(6), today, null, null, cal));
    }

    @Test void badInputIsRefused() {
        assertNotNull(LeaseRequestRules.problem("OTHER", today.plusDays(90), today, null, null, cal));
        assertNotNull(LeaseRequestRules.problem("RENEWAL", null, today, null, null, cal));
        assertNotNull(LeaseRequestRules.problem("RENEWAL", today.plusDays(90), today, null, "x".repeat(1001), cal));
    }

    @Test void onlyPendingCanBeAnswered() {
        assertNull(LeaseRequestRules.decisionProblem("PENDING", true, null));
        assertNotNull(LeaseRequestRules.decisionProblem("ACCEPTED", true, null));
        assertNotNull(LeaseRequestRules.decisionProblem("WITHDRAWN", false, "no"));
    }

    @Test void aDeclineNeedsAReason() {
        assertNotNull(LeaseRequestRules.decisionProblem("PENDING", false, null));
        assertNotNull(LeaseRequestRules.decisionProblem("PENDING", false, "  "));
        assertNull(LeaseRequestRules.decisionProblem("PENDING", false, "Building is being sold"));
    }

    @Test void scopeRules() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(PropertyScopeRules.allows(List.of(), a));
        assertTrue(PropertyScopeRules.allows(null, a));
        assertTrue(PropertyScopeRules.allows(List.of(a), a));
        assertFalse(PropertyScopeRules.allows(List.of(a), b));
        assertFalse(PropertyScopeRules.allows(List.of(a), null));
        assertEquals("?", PropertyScopeRules.placeholders(1));
        assertEquals("?, ?, ?", PropertyScopeRules.placeholders(3));
        assertEquals("?", PropertyScopeRules.placeholders(0));
    }
}
