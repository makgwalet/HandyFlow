package za.co.handyflow.platform.complianceservices.domain.model;

import java.util.Locale;
import java.util.UUID;

/** What the client list sends to the database: a safe search pattern and a status that is one of the known ones. */
public final class ClientListRules {

    private ClientListRules() {}

    /** Used in place of an owner when nobody's clients are asked for; never matches a person. */
    public static final UUID NO_OWNER = new UUID(0L, 0L);

    public static final int MAX_BULK = 200;

    /** A lower-case %text% pattern, or null when there is nothing to search for. Wildcard characters typed by the person are dropped. */
    public static String likePattern(String text) {
        if (text == null) return null;
        String t = text.replaceAll("[%_\\\\]", "").trim().toLowerCase(Locale.ROOT);
        return t.isEmpty() ? null : "%" + t + "%";
    }

    /** ACTIVE or INACTIVE in upper case; anything else (ALL, blank) means every status. */
    public static String status(String status) {
        if (status == null) return null;
        String s = status.trim().toUpperCase(Locale.ROOT);
        return "ACTIVE".equals(s) || "INACTIVE".equals(s) ? s : null;
    }

    /** Why a bulk action cannot go ahead, or null. */
    public static String bulkProblem(java.util.Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) return "Choose at least one client";
        if (ids.size() > MAX_BULK) return "Choose no more than " + MAX_BULK + " clients at a time";
        return null;
    }
}
