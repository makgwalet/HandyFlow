package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyAllocationRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyAllocationRules.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyAllocationRulesTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    static UUID id(int n) { return new UUID(0, n); }
    static Collector col(int n, String name, int open, String bal, LocalDate exp) { return new Collector(id(n), name, open, new BigDecimal(bal), exp); }
    static Unassigned acc(int n, String bal) { return new Unassigned(id(100 + n), new BigDecimal(bal)); }
    static long to(Result r, int collector) { return r.proposals().stream().filter(p -> p.collectorId().equals(id(collector))).count(); }

    @Test void spreadsEvenlyFromEqualStart() {
        Result r = CollAgencyAllocationRules.propose(List.of(col(1, "A", 0, "0", null), col(2, "B", 0, "0", null)), List.of(acc(1, "10"), acc(2, "20"), acc(3, "30"), acc(4, "40")), TODAY);
        assertEquals(2, to(r, 1)); assertEquals(2, to(r, 2)); assertNull(r.problem());
    }
    @Test void busierCollectorGetsFewer() {
        Result r = CollAgencyAllocationRules.propose(List.of(col(1, "A", 10, "0", null), col(2, "B", 0, "0", null)), List.of(acc(1, "10"), acc(2, "20"), acc(3, "30")), TODAY);
        assertEquals(0, to(r, 1)); assertEquals(3, to(r, 2));
    }
    @Test void largestBalanceGoesFirstToTheLighterLoad() {
        Result r = CollAgencyAllocationRules.propose(List.of(col(1, "A", 0, "500", null), col(2, "B", 0, "0", null)), List.of(acc(1, "10"), acc(2, "900")), TODAY);
        assertEquals(id(2), r.proposals().get(0).collectorId());
        assertEquals(id(102), r.proposals().get(0).accountId());
    }
    @Test void expiredRegistrationIsLeftOut() {
        Result r = CollAgencyAllocationRules.propose(List.of(col(1, "A", 0, "0", TODAY.minusDays(1)), col(2, "B", 0, "0", TODAY)), List.of(acc(1, "10"), acc(2, "20")), TODAY);
        assertEquals(2, to(r, 2)); assertEquals(List.of(id(1)), r.excludedCollectors());
    }
    @Test void noEligibleCollectorGivesAProblemNotAGuess() {
        Result r = CollAgencyAllocationRules.propose(List.of(col(1, "A", 0, "0", TODAY.minusDays(5))), List.of(acc(1, "10")), TODAY);
        assertTrue(r.proposals().isEmpty()); assertNotNull(r.problem());
    }
    @Test void nothingToDoIsNotAProblem() {
        Result r = CollAgencyAllocationRules.propose(List.of(), List.of(), TODAY);
        assertTrue(r.proposals().isEmpty()); assertNull(r.problem());
    }
    @Test void sameInputGivesSameAnswer() {
        List<Collector> c = List.of(col(1, "A", 0, "0", null), col(2, "B", 0, "0", null));
        List<Unassigned> a = List.of(acc(1, "10"), acc(2, "10"), acc(3, "10"));
        assertEquals(CollAgencyAllocationRules.propose(c, a, TODAY).proposals(), CollAgencyAllocationRules.propose(c, a, TODAY).proposals());
    }
}
