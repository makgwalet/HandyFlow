package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.UniverseHierarchyRules;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class UniverseHierarchyRulesTest {
    final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID();

    @Test
    void knownTypesPassAndUnknownOnesAreRefused() {
        assertNull(UniverseHierarchyRules.typeProblem(null));
        for (String t : UniverseHierarchyRules.TYPES) assertNull(UniverseHierarchyRules.typeProblem(t));
        assertNotNull(UniverseHierarchyRules.typeProblem("DEPT"));
    }

    @Test
    void frequencyMustBeInRange() {
        assertNull(UniverseHierarchyRules.frequencyProblem(null));
        assertNull(UniverseHierarchyRules.frequencyProblem(1));
        assertNull(UniverseHierarchyRules.frequencyProblem(120));
        assertNotNull(UniverseHierarchyRules.frequencyProblem(0));
        assertNotNull(UniverseHierarchyRules.frequencyProblem(121));
    }

    @Test
    void noParentIsFine() {
        assertNull(UniverseHierarchyRules.parentProblem(a, null, x -> null));
    }

    @Test
    void anAreaCannotBeItsOwnParent() {
        assertNotNull(UniverseHierarchyRules.parentProblem(a, a, x -> null));
    }

    @Test
    void anAreaCannotMoveUnderItsOwnDescendant() {
        Map<UUID, UUID> parentOf = new HashMap<>();
        parentOf.put(b, a);   // b is under a
        parentOf.put(c, b);   // c is under b
        assertNotNull(UniverseHierarchyRules.parentProblem(a, c, parentOf::get));
        assertNull(UniverseHierarchyRules.parentProblem(c, a, parentOf::get));
        assertNull(UniverseHierarchyRules.parentProblem(d, c, parentOf::get));
    }

    @Test
    void aNewAreaCanGoUnderAnyExistingOne() {
        Map<UUID, UUID> parentOf = new HashMap<>();
        parentOf.put(b, a);
        assertNull(UniverseHierarchyRules.parentProblem(null, b, parentOf::get));
    }

    @Test
    void theTreeCannotBeTooDeep() {
        UUID[] chain = new UUID[10];
        Map<UUID, UUID> parentOf = new HashMap<>();
        for (int i = 0; i < chain.length; i++) chain[i] = UUID.randomUUID();
        for (int i = 1; i < chain.length; i++) parentOf.put(chain[i], chain[i - 1]);
        assertNotNull(UniverseHierarchyRules.parentProblem(null, chain[9], parentOf::get));
        assertNull(UniverseHierarchyRules.parentProblem(null, chain[3], parentOf::get));
    }

    @Test
    void badDataThatLoopsDoesNotHangTheCheck() {
        Map<UUID, UUID> loop = new HashMap<>();
        loop.put(b, c);
        loop.put(c, b);
        assertNotNull(UniverseHierarchyRules.parentProblem(a, b, loop::get));
    }

    @Test
    void nextReviewIsLastAuditPlusFrequency() {
        assertEquals(LocalDate.of(2027, 3, 12), UniverseHierarchyRules.nextReview(LocalDate.of(2026, 3, 12), 12));
        assertNull(UniverseHierarchyRules.nextReview(null, 12));
        assertNull(UniverseHierarchyRules.nextReview(LocalDate.of(2026, 3, 12), null));
    }
}
