package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.EntityScopeRules.Pick;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EntityScopeRulesTest {
    private final UUID e1 = UUID.randomUUID(), e2 = UUID.randomUUID(), u1 = UUID.randomUUID(), u2 = UUID.randomUUID();
    private final Set<UUID> known = Set.of(e1, e2);
    private final Map<UUID, UUID> units = Map.of(u1, e1, u2, e2);

    @Test void repeatsAreDropped() {
        assertEquals(2, EntityScopeRules.distinct(List.of(new Pick(e1, null), new Pick(e1, null), new Pick(e1, u1))).size());
        assertTrue(EntityScopeRules.distinct(null).isEmpty());
    }

    @Test void validPicksHaveNoProblems() {
        assertTrue(EntityScopeRules.problems(List.of(new Pick(e1, null), new Pick(e1, u1), new Pick(e2, u2)), known, units).isEmpty());
    }

    @Test void aUnitMustBelongToTheEntityOnItsLine() {
        assertFalse(EntityScopeRules.problems(List.of(new Pick(e1, u2)), known, units).isEmpty());
    }

    @Test void unknownEntitiesAndUnitsAreRefused() {
        assertFalse(EntityScopeRules.problems(List.of(new Pick(UUID.randomUUID(), null)), known, units).isEmpty());
        assertFalse(EntityScopeRules.problems(List.of(new Pick(e1, UUID.randomUUID())), known, units).isEmpty());
        assertFalse(EntityScopeRules.problems(List.of(new Pick(null, null)), known, units).isEmpty());
    }

    @Test void universeModesAndLinksAgree() {
        assertNull(EntityScopeRules.modeProblem("ASSIGNED", 1));
        assertNull(EntityScopeRules.modeProblem("GROUP_WIDE", 0));
        assertNull(EntityScopeRules.modeProblem("UNASSIGNED", 0));
        assertNotNull(EntityScopeRules.modeProblem("ASSIGNED", 0));
        assertNotNull(EntityScopeRules.modeProblem("GROUP_WIDE", 2));
        assertNotNull(EntityScopeRules.modeProblem("UNASSIGNED", 1));
        assertNotNull(EntityScopeRules.modeProblem("EVERYTHING", 0));
        assertNotNull(EntityScopeRules.modeProblem(null, 0));
    }

    @Test void aClosedEngagementKeepsItsScope() {
        assertNotNull(EntityScopeRules.engagementProblem("CLOSED"));
        assertNull(EntityScopeRules.engagementProblem("PLANNING"));
        assertNull(EntityScopeRules.engagementProblem("FIELDWORK"));
    }

    @Test void theScopeLine() {
        assertEquals("No legal entity in scope yet.", EntityScopeRules.scopeLine(0, 0));
        assertEquals("1 legal entity in scope.", EntityScopeRules.scopeLine(1, 0));
        assertEquals("2 legal entities, 1 business unit in scope.", EntityScopeRules.scopeLine(2, 1));
        assertEquals("1 legal entity, 3 business units in scope.", EntityScopeRules.scopeLine(1, 3));
    }

    @Test void workCanBeTaggedOnlyInsideTheScope() {
        List<Pick> scope = List.of(new Pick(e1, null), new Pick(e2, u2));
        assertTrue(EntityScopeRules.withinScope(new Pick(e1, null), scope));
        assertTrue(EntityScopeRules.withinScope(new Pick(e1, u1), scope));      // a unit under an entity taken whole
        assertTrue(EntityScopeRules.withinScope(new Pick(e2, u2), scope));
        assertTrue(EntityScopeRules.withinScope(new Pick(e2, null), scope));    // no unit named: the entity is in scope through one of its units
        assertFalse(EntityScopeRules.withinScope(new Pick(e2, u1b()), scope));
        assertFalse(EntityScopeRules.withinScope(new Pick(UUID.randomUUID(), null), scope));
        assertFalse(EntityScopeRules.withinScope(null, scope));
    }

    private UUID u1b() { return UUID.randomUUID(); }

    @Test void taggingProblems() {
        List<Pick> scope = List.of(new Pick(e1, null));
        assertNull(EntityScopeRules.tagProblem(null, List.of()));               // clearing is always fine
        assertNotNull(EntityScopeRules.tagProblem(new Pick(e1, null), List.of())); // no scope yet
        assertNull(EntityScopeRules.tagProblem(new Pick(e1, u1), scope));
        assertNotNull(EntityScopeRules.tagProblem(new Pick(e2, null), scope));
    }

    @Test void droppingScopeThatIsStillTaggedIsCounted() {
        List<Pick> tags = List.of(new Pick(e1, null), new Pick(e1, u1), new Pick(e2, null));
        assertEquals(0, EntityScopeRules.stranded(tags, List.of(new Pick(e1, null), new Pick(e2, null))));
        assertEquals(1, EntityScopeRules.stranded(tags, List.of(new Pick(e1, null))));
        assertEquals(3, EntityScopeRules.stranded(tags, List.of()));
        assertEquals(0, EntityScopeRules.stranded(List.of(), List.of()));
    }
}
