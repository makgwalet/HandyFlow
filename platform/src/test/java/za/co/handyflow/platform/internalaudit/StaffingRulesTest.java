package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.StaffingRules;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StaffingRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    @Test
    void samePeopleIsNoGap() {
        assertTrue(StaffingRules.compare(List.of(A, B), List.of(B, A)).matches());
    }

    @Test
    void findsPeopleOnOneSideOnly() {
        StaffingRules.Gap g = StaffingRules.compare(List.of(A, B), List.of(B, C));
        assertEquals(List.of(A), g.plannedNotAssigned());
        assertEquals(List.of(C), g.assignedNotPlanned());
        assertFalse(g.matches());
    }

    @Test
    void repeatsAreCountedOnce() {
        StaffingRules.Gap g = StaffingRules.compare(List.of(A, A), List.of(B, B));
        assertEquals(1, g.plannedNotAssigned().size());
        assertEquals(1, g.assignedNotPlanned().size());
    }

    @Test
    void aPlanWithNoAllocationsHasNothingToCompare() {
        assertFalse(StaffingRules.comparable(null));
        assertFalse(StaffingRules.comparable(List.of()));
        assertTrue(StaffingRules.comparable(List.of(A)));
    }
}
