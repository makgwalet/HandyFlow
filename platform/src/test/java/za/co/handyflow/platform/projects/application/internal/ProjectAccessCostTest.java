package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectAccessCostTest {

    @Test void costIsHiddenUnlessAllowed() {
        ProjectAccess a = ProjectAccess.FULL.costOnlyIf(false);
        assertTrue(a.view() && a.write() && a.manageMembers());
        assertFalse(a.cost());
        assertTrue(ProjectAccess.FULL.costOnlyIf(true).cost());
    }

    @Test void noAccessStaysNoAccess() {
        assertEquals(ProjectAccess.NONE, ProjectAccess.NONE.costOnlyIf(true));
        assertEquals(ProjectAccess.NONE, ProjectAccess.NONE.costOnlyIf(false));
    }
}
