package za.co.handyflow.platform.desk.domain.model;

import java.util.Map;
import java.util.Set;

/**
 * Which status actions a ticket may take from each status. Pure rules, no state.
 * Before patch 0273 any action was accepted from any status (a CLOSED ticket could be
 * "resolved" again, a RESOLVED ticket "started" without a reopen).
 */
public final class DeskStatusRules {

    private static final Set<String> ACTIVE = Set.of("OPEN", "IN_PROGRESS", "WAITING_ON_CUSTOMER", "WAITING_ON_THIRD_PARTY");

    private static final Map<String, Set<String>> ALLOWED_FROM = Map.of(
            "START", Set.of("OPEN", "WAITING_ON_CUSTOMER", "WAITING_ON_THIRD_PARTY"),
            "WAIT_CUSTOMER", Set.of("OPEN", "IN_PROGRESS", "WAITING_ON_THIRD_PARTY"),
            "WAIT_THIRD_PARTY", Set.of("OPEN", "IN_PROGRESS", "WAITING_ON_CUSTOMER"),
            "RESOLVE", ACTIVE,
            "CLOSE", Set.of("OPEN", "IN_PROGRESS", "WAITING_ON_CUSTOMER", "WAITING_ON_THIRD_PARTY", "RESOLVED"),
            "REOPEN", Set.of("RESOLVED", "CLOSED"));

    private DeskStatusRules() {}

    /** True when the (upper-case) action is a known action. */
    public static boolean isKnownAction(String action) {
        return action != null && ALLOWED_FROM.containsKey(action);
    }

    /** True when the action may be taken from the status. Unknown actions are never allowed. */
    public static boolean allowed(String status, String action) {
        Set<String> from = action == null ? null : ALLOWED_FROM.get(action);
        return from != null && status != null && from.contains(status);
    }

    /** True when staff may still assign or edit the ticket (not closed). */
    public static boolean isEditable(String status) {
        return !"CLOSED".equals(status);
    }

    /** True when a customer may still reply through the portal (not closed). */
    public static boolean acceptsCustomerReply(String status) {
        return !"CLOSED".equals(status);
    }
}
