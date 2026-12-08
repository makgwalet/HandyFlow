package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;
import java.util.Set;

/** Guided setup progress and usage-meter status (V1141). Pure logic. Soft limits only change how a meter is shown; nothing is blocked. */
public final class SetupUsageRules {
    private SetupUsageRules() {}
    public static final String INVALID_CODE = "INVALID_USAGE_LIMIT";
    public static final Set<String> METERS = Set.of("ENGAGEMENTS_ACTIVE", "AUDITORS", "WORKPAPER_MB", "FINDINGS_OPEN");
    public static final int MAX_LIMIT = 1_000_000;
    /** At or above this share of the limit a meter is shown as near. */
    public static final double NEAR_AT = 0.8;

    /** NO_LIMIT, OK, NEAR or OVER. */
    public static String meterStatus(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        return used >= limit * NEAR_AT ? "NEAR" : "OK";
    }

    /** Null when the meter and limit are allowed; a null limit clears the limit. */
    public static String limitProblem(String meter, Integer limit) {
        if (meter == null || !METERS.contains(meter)) return "Unknown meter.";
        if (limit != null && (limit < 1 || limit > MAX_LIMIT)) return "A limit is 1 to " + MAX_LIMIT + ".";
        return null;
    }

    public record Step(String key, boolean required, boolean done) {}
    public record Progress(int required, int requiredDone, int optional, int optionalDone, int percent, String nextKey) {}

    /** Percent counts required steps only. The next step is the first required step not done, in the order given. */
    public static Progress progress(List<Step> steps) {
        int req = 0, reqDone = 0, opt = 0, optDone = 0; String next = null;
        for (Step s : steps) {
            if (s.required()) { req++; if (s.done()) reqDone++; else if (next == null) next = s.key(); }
            else { opt++; if (s.done()) optDone++; }
        }
        return new Progress(req, reqDone, opt, optDone, req == 0 ? 100 : Math.round(reqDone * 100f / req), next);
    }
}
