package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules.Step;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules.Strategy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyStrategyRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static Step step(int day, String action) { return new Step(UUID.randomUUID(), day, action, null); }
    private static Strategy strat(String name, int prio, String min, String max, Integer minDays, Integer maxDays, Step... steps) {
        return new Strategy(UUID.randomUUID(), name, prio, min == null ? null : d(min), max == null ? null : d(max), minDays, maxDays, 3, List.of(steps));
    }

    @Test void validStrategyPasses() { assertNull(CollAgencyStrategyRules.problem("Standard", 10, null, null, null, null, 3, List.of(step(7, "CALL")))); }
    @Test void problemsAreReported() {
        assertNotNull(CollAgencyStrategyRules.problem(" ", 10, null, null, null, null, 3, List.of(step(7, "CALL"))));
        assertNotNull(CollAgencyStrategyRules.problem("S", 0, null, null, null, null, 3, List.of(step(7, "CALL"))));
        assertNotNull(CollAgencyStrategyRules.problem("S", 10, d("500"), d("100"), null, null, 3, List.of(step(7, "CALL"))));
        assertNotNull(CollAgencyStrategyRules.problem("S", 10, null, null, 30, 10, 3, List.of(step(7, "CALL"))));
        assertNotNull(CollAgencyStrategyRules.problem("S", 10, null, null, null, null, 31, List.of(step(7, "CALL"))));
        assertNotNull(CollAgencyStrategyRules.problem("S", 10, null, null, null, null, 3, List.of()));
        assertNotNull(CollAgencyStrategyRules.problem("S", 10, null, null, null, null, 3, List.of(step(7, "NOPE"))));
        assertTrue(CollAgencyStrategyRules.problem("S", 10, null, null, null, null, 3, List.of(step(7, "CALL"), step(7, "SEND_REMINDER"))).contains("same day"));
    }
    @Test void daysAreCountedFromPlacement() {
        assertEquals(10, CollAgencyStrategyRules.daysSincePlaced(TODAY.minusDays(10), TODAY));
        assertEquals(0, CollAgencyStrategyRules.daysSincePlaced(TODAY.plusDays(3), TODAY));
        assertEquals(0, CollAgencyStrategyRules.daysSincePlaced(null, TODAY));
    }
    @Test void bandsAreInclusive() {
        Strategy s = strat("Mid", 10, "100", "500", 5, 30, step(7, "CALL"));
        assertTrue(CollAgencyStrategyRules.matches(s, d("100"), 5));
        assertTrue(CollAgencyStrategyRules.matches(s, d("500"), 30));
        assertFalse(CollAgencyStrategyRules.matches(s, d("99.99"), 10));
        assertFalse(CollAgencyStrategyRules.matches(s, d("200"), 31));
    }
    @Test void pickUsesOrderThenName() {
        Strategy a = strat("B", 20, null, null, null, null, step(7, "CALL")), b = strat("A", 20, null, null, null, null, step(7, "CALL")), c = strat("Z", 5, "1000", null, null, null, step(7, "CALL"));
        assertEquals("A", CollAgencyStrategyRules.pick(List.of(a, b), d("50"), 10).name());
        assertEquals("Z", CollAgencyStrategyRules.pick(List.of(a, b, c), d("2000"), 10).name());
        assertNull(CollAgencyStrategyRules.pick(List.of(c), d("50"), 10));
    }
    @Test void skipReasons() {
        assertEquals("A dispute is open.", CollAgencyStrategyRules.skipReason(true, null, false, null, 3, TODAY));
        assertTrue(CollAgencyStrategyRules.skipReason(false, TODAY.plusDays(2), false, null, 3, TODAY).contains("promise to pay is open"));
        assertNull(CollAgencyStrategyRules.skipReason(false, TODAY.minusDays(2), false, null, 3, TODAY));   // broken promise does not hold a step back
        assertNull(CollAgencyStrategyRules.skipReason(false, TODAY.plusDays(2), true, null, 3, TODAY));      // paid since the promise
        assertTrue(CollAgencyStrategyRules.skipReason(false, null, false, TODAY.minusDays(1), 3, TODAY).contains("contacted 1 day"));
        assertNull(CollAgencyStrategyRules.skipReason(false, null, false, TODAY.minusDays(3), 3, TODAY));
    }
    @Test void latestDueStepIsSuggestedAndEarlierPassedOver() {
        Step s7 = step(7, "SEND_REMINDER"), s14 = step(14, "CALL"), s30 = step(30, "SEND_DEMAND");
        var d1 = CollAgencyStrategyRules.decide(List.of(s7, s14, s30), 20, Set.of());
        assertEquals(s14.id(), d1.suggest().id());
        assertEquals(List.of(s7.id()), d1.passedOver().stream().map(Step::id).toList());
        var d2 = CollAgencyStrategyRules.decide(List.of(s7, s14, s30), 20, Set.of(s14.id(), s7.id()));
        assertNull(d2.suggest());
        assertNull(CollAgencyStrategyRules.decide(List.of(s7), 3, Set.of()).suggest());
    }
    @Test void titleNamesTheDebtorAndInstruction() {
        String t = CollAgencyStrategyRules.title(new Step(UUID.randomUUID(), 7, "CALL", "Ask for a date"), "J Debtor", 12);
        assertTrue(t.startsWith("Call: J Debtor (12 days since placement)") && t.endsWith("Ask for a date"));
    }
}
