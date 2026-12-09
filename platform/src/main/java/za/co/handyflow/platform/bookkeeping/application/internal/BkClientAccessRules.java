package za.co.handyflow.platform.bookkeeping.application.internal;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which clients a member of staff can work on (Bookkeeping audit B10). Pure, so it is tested without Spring. */
public final class BkClientAccessRules {

    private BkClientAccessRules() {}

    public static final List<String> ROLES = List.of("BOOKKEEPER", "REVIEWER", "MANAGER");

    /** Resources whose URL names the thing, not the client: /api/v1/bookkeeping/{resource}/{id}. Value is the table holding client_id. */
    public static final java.util.Map<String, String> RESOURCE_TABLES = java.util.Map.of(
            "bank-accounts", "bk_bank_accounts", "journal-entries", "bk_journal_entries", "periods", "bk_periods",
            "invoices", "bk_invoices", "time-entries", "bk_time_entries", "service-agreements", "bk_service_agreements",
            "handovers", "bk_handovers");

    private static final String UUID_RE = "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})";
    private static final Pattern CLIENT_URL = Pattern.compile("^/api/v1/bookkeeping/clients/" + UUID_RE + "(?:/.*)?$");
    private static final Pattern RESOURCE_URL = Pattern.compile("^/api/v1/bookkeeping/([a-z-]+)/" + UUID_RE + "(?:/.*)?$");

    public static boolean canAccess(boolean seesAll, Set<UUID> assigned, UUID clientId) {
        return seesAll || (clientId != null && assigned != null && assigned.contains(clientId));
    }

    public static <T> List<T> visible(boolean seesAll, Set<UUID> assigned, List<T> items, Function<T, UUID> clientOf) {
        if (seesAll) return items;
        return items.stream().filter(i -> canAccess(false, assigned, clientOf.apply(i))).toList();
    }

    /** The client id named in a URL like /clients/{id}/..., or null. */
    public static UUID clientIdIn(String path) {
        Matcher m = CLIENT_URL.matcher(path);
        return m.matches() ? UUID.fromString(m.group(1)) : null;
    }

    /** {resource, id} for a URL like /periods/{id}/close when the resource is one we can trace to a client, or null. */
    public static String[] resourceIn(String path) {
        Matcher m = RESOURCE_URL.matcher(path);
        if (!m.matches() || !RESOURCE_TABLES.containsKey(m.group(1))) return null;
        return new String[]{m.group(1), m.group(2)};
    }

    public static String assignProblem(String role, boolean alreadyAssignedInThatRole) {
        if (role == null || !ROLES.contains(role)) return "Role must be one of " + String.join(", ", ROLES);
        if (alreadyAssignedInThatRole) return "That person already has this role on the client";
        return null;
    }

    public static String denied() {
        return "You are not assigned to this client. Ask a manager to assign you.";
    }
}
