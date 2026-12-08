package za.co.handyflow.platform.accountant.application.internal;

import java.util.List;
import java.util.Locale;

/** Typing in a client picker: what to match, and the LIKE pattern for it. Pure, so it is tested without Spring. */
public final class ClientSearchRules {
    private ClientSearchRules() {}

    public static final char ESCAPE = '!';
    public static final int MAX_LENGTH = 60;

    /** Lower-case trimmed text, or null when there is nothing to search for. */
    public static String clean(String q) {
        if (q == null) return null;
        String t = q.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        return t.length() > MAX_LENGTH ? t.substring(0, MAX_LENGTH) : t;
    }

    /** {@code %text%} with LIKE's own characters made literal (escape character {@value #ESCAPE}). Null for no search. */
    public static String likePattern(String q) {
        String t = clean(q);
        if (t == null) return null;
        String esc = t.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + esc + "%";
    }

    /** True when any of the client's names or numbers contains the text. Used where the list is already in memory. */
    public static boolean matches(String q, List<String> fields) {
        String t = clean(q);
        if (t == null) return true;
        for (String f : fields) if (f != null && f.toLowerCase(Locale.ROOT).contains(t)) return true;
        return false;
    }
}
