package za.co.handyflow.platform.desk.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * What a customer's reply does to a ticket. Pure rules, no I/O.
 * <ul>
 *   <li>Open, in progress, or waiting on a third party: nothing changes (the reply is just added).</li>
 *   <li>Waiting on the customer: work resumes (in progress).</li>
 *   <li>Resolved, inside the reopening window: the ticket reopens as in progress.</li>
 *   <li>Resolved, past the window, or closed: a new linked follow-up ticket is created; the old case is left alone.</li>
 * </ul>
 */
public final class DeskReopenRules {

    public enum Action { NONE, RESUME, REOPEN, FOLLOW_UP }

    public static final int DEFAULT_WINDOW_DAYS = 7;
    public static final int MAX_WINDOW_DAYS = 90;
    public static final Set<String> SLA_POLICIES = Set.of("RESTART", "CONTINUE");
    public static final String DEFAULT_SLA_POLICY = "RESTART";

    private DeskReopenRules() {}

    public static Action onCustomerReply(String status, Instant resolvedAt, Instant now, int windowDays) {
        if (status == null) return Action.NONE;
        return switch (status) {
            case "WAITING_ON_CUSTOMER" -> Action.RESUME;
            case "RESOLVED" -> withinWindow(resolvedAt, now, windowDays) ? Action.REOPEN : Action.FOLLOW_UP;
            case "CLOSED" -> Action.FOLLOW_UP;
            default -> Action.NONE;
        };
    }

    /** A window of 0 days means resolved tickets are never reopened; a missing resolution time counts as inside the window. */
    static boolean withinWindow(Instant resolvedAt, Instant now, int windowDays) {
        if (windowDays <= 0) return false;
        if (resolvedAt == null) return true;
        return !now.isAfter(resolvedAt.plus(Duration.ofDays(windowDays)));
    }

    /** Message when the window cannot be used, otherwise null. */
    public static String windowProblem(Integer days) {
        if (days == null) return null;
        return days < 0 || days > MAX_WINDOW_DAYS ? "The reopening window must be 0 to " + MAX_WINDOW_DAYS + " days." : null;
    }
}
