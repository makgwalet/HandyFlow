package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Collections Agency tier limits. Pure rules. Three things are counted: active creditor clients, active collectors and open debtor accounts.
 * Only adding a creditor client or a collector can be refused, and only when enforcement is ENFORCE; open debtor accounts are counted and shown but never refused,
 * because refusing would stop a placement or an import part-way through. Nothing here applies to reading, working or keeping what already exists.
 */
public final class CollAgencyEntitlementRules {
    private CollAgencyEntitlementRules() {}

    public enum Mode { OFF, MONITOR, ENFORCE }

    public static final String CREDITOR_CLIENTS = "CREDITOR_CLIENTS", COLLECTORS = "COLLECTORS", ACTIVE_ACCOUNTS = "ACTIVE_ACCOUNTS";
    public static final List<String> KEYS = List.of(CREDITOR_CLIENTS, COLLECTORS, ACTIVE_ACCOUNTS);
    public static final List<String> REFUSABLE = List.of(CREDITOR_CLIENTS, COLLECTORS);
    public static final Map<String, String> LABEL = Map.of(CREDITOR_CLIENTS, "active creditor clients", COLLECTORS, "active collectors", ACTIVE_ACCOUNTS, "open debtor accounts");

    /** NO_LIMIT, OK, NEAR (80 percent or more), AT_LIMIT (100 percent) or OVER (past it). */
    public static String status(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        if (used == limit) return "AT_LIMIT";
        return used >= limit * 0.8 ? "NEAR" : "OK";
    }

    /** What the extras past the included allowance would cost for a month, excl. VAT. Zero when within it, unlimited, or no extra price is set. */
    public static BigDecimal extraCharge(long used, Integer included, BigDecimal unitPrice) {
        if (included == null || unitPrice == null || used <= included) return BigDecimal.ZERO;
        return unitPrice.multiply(BigDecimal.valueOf(used - included));
    }

    public static Mode parse(String s) {
        if (s == null) return Mode.OFF;
        try { return Mode.valueOf(s.trim().toUpperCase()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Enforcement must be OFF, MONITOR or ENFORCE."); }
    }

    public static boolean wouldExceed(long used, long adding, Integer limit) {
        return limit != null && used + adding > limit;
    }

    /** The message for a refused addition, or null when allowed. Only ENFORCE refuses, and only for a refusable key. */
    public static String refusal(Mode mode, String key, long used, long adding, Integer limit, String tierName) {
        if (mode != Mode.ENFORCE || !REFUSABLE.contains(key) || !wouldExceed(used, adding, limit)) return null;
        return "Your " + tierName + " tier allows " + limit + " " + LABEL.get(key) + " and you are at " + used
                + ". Nothing you already have has been touched. Ask your administrator to move to a larger tier.";
    }

    /** Why a limit value cannot be saved, or null. A blank value means no limit. */
    public static String limitProblem(String key, Integer value, java.math.BigDecimal extraPrice) {
        if (!KEYS.contains(key)) return "The limit must be one of " + String.join(", ", KEYS) + ".";
        if (value != null && value < 1) return "A limit must be at least 1, or left empty for no limit.";
        if (extraPrice != null && extraPrice.signum() < 0) return "The price of an extra cannot be negative.";
        return null;
    }

    public static String tierCodeProblem(String code, String name) {
        if (code == null || !code.matches("[A-Z][A-Z0-9_]{1,29}")) return "The tier code must be 2 to 30 capital letters, digits or underscores, starting with a letter.";
        if (name == null || name.trim().isEmpty()) return "Give the tier a name.";
        return null;
    }
}
