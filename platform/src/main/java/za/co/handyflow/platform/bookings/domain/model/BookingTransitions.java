package za.co.handyflow.platform.bookings.domain.model;

import java.util.Set;

/**
 * Which booking status can move to which. Pure; used by the Booking entity and by tests, so there is one table.
 * Truck-stop reservations (Fuel) are created PENDING and never confirmed, so they may be completed, cancelled or marked no-show from PENDING.
 */
public final class BookingTransitions {

    private BookingTransitions() {}

    public static final Set<String> OPEN = Set.of("PENDING", "CONFIRMED", "IN_PROGRESS");
    public static final Set<String> FINISHED = Set.of("COMPLETED", "CANCELLED", "NO_SHOW");

    public static boolean canConfirm(String status)    { return "PENDING".equals(status); }
    public static boolean canStart(String status)      { return "CONFIRMED".equals(status); }
    public static boolean canComplete(String status)   { return OPEN.contains(status); }
    public static boolean canCancel(String status)     { return OPEN.contains(status); }
    public static boolean canNoShow(String status)     { return OPEN.contains(status); }
    public static boolean canReschedule(String status) { return "PENDING".equals(status) || "CONFIRMED".equals(status); }
}
