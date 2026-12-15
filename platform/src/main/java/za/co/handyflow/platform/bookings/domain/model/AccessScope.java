package za.co.handyflow.platform.bookings.domain.model;

import java.util.Collection;

/**
 * How much of the diary a signed-in person may see. Pure, so it can be tested.
 * ALL: reads or manages the business's bookings. OWN: only the bookings of the staff member their login is linked to. NONE: neither.
 */
public enum AccessScope {
    ALL, OWN, NONE;

    public static AccessScope of(Collection<String> authorities) {
        if (authorities == null) return NONE;
        for (String a : new String[]{"BOOKINGS_READ", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN"}) {
            if (authorities.contains(a)) return ALL;
        }
        return authorities.contains("BOOKINGS_OWN") ? OWN : NONE;
    }

    /** May this booking be seen by someone limited to {@code ownStaffId}? Always true for ALL (ownStaffId null). */
    public static boolean canSee(java.util.UUID ownStaffId, java.util.UUID bookingStaffId) {
        return ownStaffId == null || ownStaffId.equals(bookingStaffId);
    }
}
