package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Bookkeeping tier limits (D4). Pure rules. A warning at 80 and at 100 percent; a block only for adding a new client file and only when enforcement is ENFORCE;
 * nothing here ever applies to reading or keeping existing books, journals, reconciliations or the audit trail.
 */
public final class BkEntitlementRules {
    private BkEntitlementRules() {}

    public enum Mode { OFF, MONITOR, ENFORCE }

    public static final String CLIENT_FILES = "CLIENT_FILES", USERS = "USERS";
    public static final List<String> KEYS = List.of(CLIENT_FILES, USERS);
    public static final Map<String, String> LABEL = Map.of(CLIENT_FILES, "active client files", USERS, "people with Bookkeeping access");

    /** Where usage stands against a limit: NO_LIMIT, OK, NEAR (80 percent or more), AT_LIMIT (100 percent), OVER (past it). */
    public static String status(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        if (used == limit) return "AT_LIMIT";
        return used >= limit * 0.8 ? "NEAR" : "OK";
    }

    /** What the extras past the included allowance would cost for a month, excl. VAT. Zero when within the allowance, unlimited, or the extra price is not fixed. */
    public static BigDecimal extraCharge(long used, Integer included, BigDecimal unitPrice) {
        if (included == null || unitPrice == null || used <= included) return BigDecimal.ZERO;
        return unitPrice.multiply(BigDecimal.valueOf(used - included));
    }

    public static Mode parse(String s) {
        if (s == null) return Mode.OFF;
        try { return Mode.valueOf(s.trim().toUpperCase()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Enforcement must be OFF, MONITOR or ENFORCE."); }
    }

    /** True when adding {@code adding} more would go past the limit. A missing limit never blocks. */
    public static boolean wouldExceed(long used, long adding, Integer limit) {
        return limit != null && used + adding > limit;
    }

    /** The message for a refused addition, or null when it is allowed. Only ENFORCE refuses. */
    public static String refusal(Mode mode, String key, long used, long adding, Integer limit, String tierName) {
        if (mode != Mode.ENFORCE || !wouldExceed(used, adding, limit)) return null;
        return "Your " + tierName + " tier allows " + limit + " " + LABEL.get(key) + " and you are at " + used
                + ". Nothing you already have has been touched. Ask your administrator to move to a larger tier.";
    }

    public record Tier(String code, int sortOrder, Map<String, Integer> limits) {}

    /** The next tier up whose limits the present usage already fits, or null. */
    public static String nextTierThatFits(int currentSort, List<Tier> tiers, Map<String, Long> used) {
        return tiers.stream().filter(t -> t.sortOrder() > currentSort).sorted(Comparator.comparingInt(Tier::sortOrder))
                .filter(t -> KEYS.stream().noneMatch(k -> t.limits().get(k) != null && used.getOrDefault(k, 0L) > t.limits().get(k)))
                .map(Tier::code).findFirst().orElse(null);
    }
}
