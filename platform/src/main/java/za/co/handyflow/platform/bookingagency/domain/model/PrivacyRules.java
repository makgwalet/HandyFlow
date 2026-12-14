package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/** Decisions about customer personal information (POPIA). Pure. */
public final class PrivacyRules {

    private PrivacyRules() {}

    public static final String REMOVED_NAME = "Removed customer";

    /** Looking at a diary or list is logged at most once per person, client and kind in this many minutes, or the log would fill with page refreshes. */
    public static final Duration VIEW_LOG_WINDOW = Duration.ofMinutes(10);

    /**
     * Customer details may be removed only from a client that has left (is inactive), and only when the person types the client's
     * name to confirm. Null when it is fine. The codes are shown to the person by {@link #message}.
     */
    public static String removeProblem(String clientStatus, String typedName, String tradingName) {
        if (!"INACTIVE".equals(clientStatus)) return "CLIENT_STILL_ACTIVE";
        if (typedName == null || tradingName == null || !norm(typedName).equals(norm(tradingName))) return "CONFIRMATION_MISMATCH";
        return null;
    }

    public static String message(String code) {
        return switch (code) {
            case "CLIENT_STILL_ACTIVE" -> "Deactivate the client first. Customer details can only be removed once the client has left.";
            case "CONFIRMATION_MISMATCH" -> "Type the client's name exactly to confirm.";
            default -> "This cannot be done.";
        };
    }

    /** True when the earlier log entry is old enough that a new one should be written. */
    public static boolean shouldLogView(Instant lastLoggedAt, Instant now) {
        return lastLoggedAt == null || Duration.between(lastLoggedAt, now).compareTo(VIEW_LOG_WINDOW) >= 0;
    }

    private static String norm(String s) { return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT); }
}
