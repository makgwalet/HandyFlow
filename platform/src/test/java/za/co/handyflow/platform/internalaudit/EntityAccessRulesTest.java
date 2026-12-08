package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.EntityAccessRules.Grant;
import za.co.handyflow.platform.internalaudit.application.internal.EntityAccessRules.Line;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EntityAccessRulesTest {
    private final UUID org = UUID.randomUUID(), org2 = UUID.randomUUID(), e1 = UUID.randomUUID(), e2 = UUID.randomUUID(), u1 = UUID.randomUUID(), u1b = UUID.randomUUID();
    private final Map<UUID, UUID> entityOrg = Map.of(e1, org, e2, org2);

    private boolean view(boolean on, boolean exempt, List<Line> scope, List<Grant> grants) { return EntityAccessRules.mayView(on, exempt, scope, grants, entityOrg); }

    @Test void switchOffOrExemptOrNoScopeMeansNoLimit() {
        List<Line> scope = List.of(new Line(e1, null));
        assertTrue(view(false, false, scope, List.of()));
        assertTrue(view(true, true, scope, List.of()));
        assertTrue(view(true, false, List.of(), List.of()));
        assertTrue(view(true, false, null, List.of()));
    }

    @Test void withNoAssignmentAScopedEngagementIsHidden() {
        assertFalse(view(true, false, List.of(new Line(e1, null)), List.of()));
    }

    @Test void anEntityAssignmentCoversThatEntityAndItsUnits() {
        List<Grant> g = List.of(new Grant("LEGAL_ENTITY", e1));
        assertTrue(view(true, false, List.of(new Line(e1, null)), g));
        assertTrue(view(true, false, List.of(new Line(e1, u1)), g));
        assertFalse(view(true, false, List.of(new Line(e2, null)), g));
    }

    @Test void anOrganisationAssignmentCoversItsEntitiesOnly() {
        List<Grant> g = List.of(new Grant("ORGANISATION", org));
        assertTrue(view(true, false, List.of(new Line(e1, null)), g));
        assertFalse(view(true, false, List.of(new Line(e2, null)), g));
    }

    @Test void aUnitAssignmentCoversOnlyThatUnit() {
        List<Grant> g = List.of(new Grant("BUSINESS_UNIT", u1));
        assertTrue(view(true, false, List.of(new Line(e1, u1)), g));
        assertFalse(view(true, false, List.of(new Line(e1, u1b)), g));
        assertFalse(view(true, false, List.of(new Line(e1, null)), g)); // the whole entity is wider than one unit
    }

    @Test void anEngagementSpanningEntitiesNeedsEveryOneCovered() {
        List<Line> scope = List.of(new Line(e1, null), new Line(e2, null));
        assertFalse(view(true, false, scope, List.of(new Grant("LEGAL_ENTITY", e1))));
        assertTrue(view(true, false, scope, List.of(new Grant("LEGAL_ENTITY", e1), new Grant("LEGAL_ENTITY", e2))));
        assertTrue(view(true, false, scope, List.of(new Grant("ORGANISATION", org), new Grant("ORGANISATION", org2))));
    }

    @Test void junkGrantsCoverNothing() {
        assertFalse(view(true, false, List.of(new Line(e1, null)), List.of(new Grant("TENANT", org), new Grant(null, e1), new Grant("LEGAL_ENTITY", null))));
    }

    @Test void onlyTheExemptAuthoritiesSeeAcrossEntities() {
        assertTrue(EntityAccessRules.exempt(Set.of("AUDIT_CROSS_ENTITY_READ")));
        assertTrue(EntityAccessRules.exempt(Set.of("AUDIT_ADMIN")));
        assertTrue(EntityAccessRules.exempt(Set.of("AUDIT_HEAD_APPROVE")));
        assertFalse(EntityAccessRules.exempt(Set.of("AUDIT_READ", "AUDIT_MANAGE", "AUDIT_ENGAGEMENT_MANAGE")));
        assertFalse(EntityAccessRules.exempt(null));
    }
}
