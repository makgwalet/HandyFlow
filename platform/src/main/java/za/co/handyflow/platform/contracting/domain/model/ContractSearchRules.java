package za.co.handyflow.platform.contracting.domain.model;

import java.util.Locale;

/** Turns what someone typed in the contract search box into a safe LIKE pattern. Pure. */
public final class ContractSearchRules {
    private ContractSearchRules() {}

    public static final int MAX_LENGTH = 100;

    /** {@code %text%} in lower case with LIKE's own characters escaped by a backslash, or null when there is nothing to search for. */
    public static String pattern(String typed) {
        if (typed == null) return null;
        String t = typed.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        if (t.length() > MAX_LENGTH) t = t.substring(0, MAX_LENGTH);
        return "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
