package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;
import java.util.Map;

/**
 * Internal Audit tier limits (G17). Pure rules. The principles from the 8 December decision are built in: a warning at 80 and at 100 percent, a block only for
 * adding something new and only when enforcement is on, and nothing here ever applies to reading or keeping existing evidence, findings, reports or the audit trail.
 */
public final class AuditEntitlementRules {
    private AuditEntitlementRules() {}

    public enum Mode { OFF, MONITOR, ENFORCE }

    public static final String USERS = "USERS", ENTITIES = "LEGAL_ENTITIES", ENGAGEMENTS = "ACTIVE_ENGAGEMENTS", STORAGE = "STORAGE_MB";
    public static final List<String> KEYS = List.of(USERS, ENTITIES, ENGAGEMENTS, STORAGE);
    public static final Map<String, String> LABEL = Map.of(USERS, "people with Internal Audit access", ENTITIES, "legal entities", ENGAGEMENTS, "active engagements", STORAGE, "MB of stored files");

    /** Where usage stands against a limit: NO_LIMIT, OK, NEAR (80 percent or more), AT_LIMIT (100 percent), OVER (past it). */
    public static String status(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        if (used == limit) return "AT_LIMIT";
        return used >= limit * 0.8 ? "NEAR" : "OK";
    }

    public static Mode parse(String s) {
        if (s == null) return Mode.OFF;
        try { return Mode.valueOf(s.trim().toUpperCase()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Enforcement must be OFF, MONITOR or ENFORCE."); }
    }

    /** True when adding {@code adding} more would go past the limit. A missing limit never blocks. */
    public static boolean wouldExceed(long used, long adding, Integer limit) {
        return limit != null && used + adding > limit;
    }

    /** The message for a refused addition, or null when it is allowed. Only ENFORCE refuses; only adding something new is ever checked. */
    public static String refusal(Mode mode, String key, long used, long adding, Integer limit, String tierName) {
        if (mode != Mode.ENFORCE || !wouldExceed(used, adding, limit)) return null;
        return "Your " + tierName + " tier allows " + limit + " " + LABEL.get(key) + " and you are at " + used
                + ". Nothing you already have has been touched. Ask your administrator to move to a larger tier.";
    }

    /** The cheapest tier above the current one whose limits the present usage already fits, or null. {@code tiers} are in order, each limit map keyed by {@link #KEYS}. */
    public record Tier(String code, int sortOrder, Map<String, Integer> limits) {}

    public static String nextTierThatFits(int currentSort, List<Tier> tiers, Map<String, Long> used) {
        return tiers.stream().filter(t -> t.sortOrder() > currentSort).sorted(java.util.Comparator.comparingInt(Tier::sortOrder))
                .filter(t -> KEYS.stream().noneMatch(k -> t.limits().get(k) != null && used.getOrDefault(k, 0L) > t.limits().get(k)))
                .map(Tier::code).findFirst().orElse(null);
    }
}
