package za.co.handyflow.platform.bookings;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookings.domain.model.RoomRules;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules.Span;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RoomRulesTest {

    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);

    @Test
    void nameIsRequiredAndBounded() {
        assertNotNull(RoomRules.nameProblem(null));
        assertNotNull(RoomRules.nameProblem("   "));
        assertNull(RoomRules.nameProblem("Chair 1"));
        assertNotNull(RoomRules.nameProblem("x".repeat(101)));
        assertEquals("Chair 1", RoomRules.clean("  Chair   1 "));
    }

    @Test
    void aRoomIsFreeUntilSomethingOverlaps() {
        Span keep = new Span(600, 660);
        assertTrue(RoomRules.isFree(null, keep));
        assertTrue(RoomRules.isFree(List.of(new Span(660, 720)), keep));   // touching is fine
        assertFalse(RoomRules.isFree(List.of(new Span(630, 700)), keep));
    }

    @Test
    void anyFreeNeedsOnlyOneFreeRoom() {
        Map<UUID, List<Span>> busy = new LinkedHashMap<>();
        busy.put(A, List.of(new Span(600, 660)));
        busy.put(B, List.of(new Span(600, 660)));
        assertFalse(RoomRules.anyFree(busy, new Span(600, 660)));
        busy.put(C, List.of());
        assertTrue(RoomRules.anyFree(busy, new Span(600, 660)));
        assertFalse(RoomRules.anyFree(Map.of(), new Span(600, 660)));
    }

    @Test
    void pickTakesTheLeastBusyFreeRoomAndTheFirstOnATie() {
        Map<UUID, List<Span>> busy = new LinkedHashMap<>();
        busy.put(A, List.of(new Span(0, 60), new Span(120, 180)));
        busy.put(B, List.of(new Span(0, 60)));
        busy.put(C, List.of());
        Span keep = new Span(600, 660);
        assertEquals(C, RoomRules.pick(List.of(A, B, C), busy, keep, null));
        busy.put(C, List.of(new Span(610, 640)));
        assertEquals(B, RoomRules.pick(List.of(A, B, C), busy, keep, null));
        busy.put(B, List.of());
        busy.put(A, List.of());
        assertEquals(A, RoomRules.pick(List.of(A, B), busy, keep, null));
    }

    @Test
    void pickKeepsThePreferredRoomWhileItIsFreeAndMovesWhenItIsNot() {
        Map<UUID, List<Span>> busy = new LinkedHashMap<>();
        busy.put(A, List.of());
        busy.put(B, List.of());
        Span keep = new Span(600, 660);
        assertEquals(B, RoomRules.pick(List.of(A, B), busy, keep, B));
        busy.put(B, List.of(new Span(630, 700)));
        assertEquals(A, RoomRules.pick(List.of(A, B), busy, keep, B));
        // a preferred room that is no longer eligible is ignored
        assertEquals(A, RoomRules.pick(List.of(A), busy, keep, C));
    }

    @Test
    void pickReturnsNullWhenEveryRoomIsTaken() {
        Map<UUID, List<Span>> busy = Map.of(A, List.of(new Span(590, 670)));
        assertNull(RoomRules.pick(List.of(A), busy, new Span(600, 660), null));
        assertNull(RoomRules.pick(List.of(), Map.of(), new Span(600, 660), null));
    }
}
