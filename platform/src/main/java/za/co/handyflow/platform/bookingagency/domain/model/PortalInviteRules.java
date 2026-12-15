package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Instant;

/**
 * What a portal invite looks like to staff, and what they may do with it.
 * Stored status stays PENDING / ACTIVE / REVOKED; "expired" is worked out from the expiry time.
 */
public final class PortalInviteRules {
    private PortalInviteRules() {}

    public static final int INVITE_DAYS = 7;

    public static final String WAITING = "WAITING";
    public static final String EXPIRED = "EXPIRED";
    public static final String ACTIVE = "ACTIVE";
    public static final String REMOVED = "REMOVED";

    public static String state(String status, Instant expiresAt, Instant now) {
        if ("ACTIVE".equals(status)) return ACTIVE;
        if ("PENDING".equals(status)) {
            return expiresAt != null && now.isBefore(expiresAt) ? WAITING : EXPIRED;
        }
        return REMOVED;
    }

    /** A new link can be sent while the person has not joined yet, whether the old one ran out or not. */
    public static boolean canResend(String state) {
        return WAITING.equals(state) || EXPIRED.equals(state);
    }

    public static boolean canRemove(String state) {
        return !REMOVED.equals(state);
    }

    public static String cleanEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
