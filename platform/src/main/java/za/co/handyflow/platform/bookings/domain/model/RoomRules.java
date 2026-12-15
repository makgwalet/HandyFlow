package za.co.handyflow.platform.bookings.domain.model;

import za.co.handyflow.platform.bookings.domain.model.SchedulingRules.Span;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rules for rooms (chairs, bays, treatment rooms). Pure: no database. A room is busy for the buffered span of each active booking in it,
 * the same way a person is, so the same rule that stops a person being double-booked stops a room being double-booked.
 */
public final class RoomRules {

    private RoomRules() {}

    public static final int MAX_NAME = 100;
    public static final int MAX_ROOMS_PER_SERVICE = 50;

    /** Why a room name cannot be used, or null. */
    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) return "Give the room a name.";
        if (name.trim().length() > MAX_NAME) return "The name must be " + MAX_NAME + " characters or fewer.";
        return null;
    }

    public static String clean(String name) {
        return name == null ? null : name.trim().replaceAll("\\s+", " ");
    }

    /** True when the span clashes with nothing in {@code busy}. */
    public static boolean isFree(List<Span> busy, Span keep) {
        return busy == null || busy.stream().noneMatch(keep::overlaps);
    }

    /** True when at least one of the rooms is free for this span. {@code busyByRoom} holds each eligible room's busy spans. */
    public static boolean anyFree(Map<UUID, List<Span>> busyByRoom, Span keep) {
        for (List<Span> busy : busyByRoom.values()) if (isFree(busy, keep)) return true;
        return false;
    }

    /**
     * Which room to use. The room the booking already has is kept when it is still free (so moving a booking does not shuffle rooms);
     * otherwise the free room with the fewest bookings that day, and the first in the list on a tie. Null when none is free.
     *
     * @param order      the eligible rooms in a steady order (by name)
     * @param busyByRoom each room's busy spans for the day
     */
    public static UUID pick(List<UUID> order, Map<UUID, List<Span>> busyByRoom, Span keep, UUID preferred) {
        if (preferred != null && order.contains(preferred) && isFree(busyByRoom.get(preferred), keep)) return preferred;
        UUID best = null;
        int bestCount = Integer.MAX_VALUE;
        for (UUID room : order) {
            List<Span> busy = busyByRoom.get(room);
            if (!isFree(busy, keep)) continue;
            int count = busy == null ? 0 : busy.size();
            if (count < bestCount) { best = room; bestCount = count; }
        }
        return best;
    }

    public static String noRoomMessage() { return "No room is free at that time. Please choose another time."; }

    public static String noRoomSetUpMessage() { return "This service needs a room, but none of its rooms is active."; }
}
