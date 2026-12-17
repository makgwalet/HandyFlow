package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksBoardAccessRulesTest {
    private final UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);

    @Test void aCompanyBoardIsOpenToEveryone() {
        assertTrue(TasksBoardAccessRules.mayOpen("COMPANY", false, false));
        assertFalse(TasksBoardAccessRules.isAdminOnlyAccess("COMPANY", false, true));
    }
    @Test void aMembersBoardIsOpenToMembersAndAdministratorsOnly() {
        assertTrue(TasksBoardAccessRules.mayOpen("MEMBERS", true, false));
        assertTrue(TasksBoardAccessRules.mayOpen("MEMBERS", false, true));
        assertFalse(TasksBoardAccessRules.mayOpen("MEMBERS", false, false));
    }
    @Test void onlyAnAdministratorWhoIsNotAMemberIsRecorded() {
        assertTrue(TasksBoardAccessRules.isAdminOnlyAccess("MEMBERS", false, true));
        assertFalse(TasksBoardAccessRules.isAdminOnlyAccess("MEMBERS", true, true));
        assertFalse(TasksBoardAccessRules.isAdminOnlyAccess("MEMBERS", true, false));
    }
    @Test void visibilityIsOneOfTwoValues() {
        assertEquals("COMPANY", TasksBoardAccessRules.requireVisibility(null));
        assertEquals("MEMBERS", TasksBoardAccessRules.requireVisibility(" members "));
        assertThrows(IllegalArgumentException.class, () -> TasksBoardAccessRules.requireVisibility("PRIVATE"));
    }
    @Test void aMembersBoardNeedsAMember() {
        assertThrows(IllegalArgumentException.class, () -> TasksBoardAccessRules.requireMembers("MEMBERS", List.of()));
        assertThrows(IllegalArgumentException.class, () -> TasksBoardAccessRules.requireMembers("MEMBERS", null));
        assertEquals(List.of(), TasksBoardAccessRules.requireMembers("COMPANY", null));
        assertEquals(List.of(a, b), TasksBoardAccessRules.requireMembers("MEMBERS", java.util.Arrays.asList(a, null, b, a)));
    }
    @Test void changeListsWhoIsAddedAndWhoIsRemoved() {
        TasksBoardAccessRules.Change ch = TasksBoardAccessRules.change(Set.of(a, b), List.of(b, c));
        assertEquals(List.of(c), ch.add());
        assertEquals(List.of(a), ch.remove());
        assertTrue(TasksBoardAccessRules.change(Set.of(a), List.of(a)).isEmpty());
    }
    @Test void theAuditWording() {
        assertEquals("visibility COMPANY to MEMBERS; 2 members added", TasksBoardAccessRules.describeChange("COMPANY", "MEMBERS", 2, 0));
        assertEquals("1 member added; 1 member removed", TasksBoardAccessRules.describeChange("MEMBERS", "MEMBERS", 1, 1));
        assertEquals("no change", TasksBoardAccessRules.describeChange("COMPANY", "COMPANY", 0, 0));
    }
}
