package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Set;

/** Rules for the access log. */
public final class AccessLogRules {
    private AccessLogRules() {}

    /** The same person opening the same workpaper again within this many minutes is one entry. */
    public static final int REPEAT_MINUTES = 10;
    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 500;
    /** Downloads the browser may report. Opening a workpaper is only ever logged by the server. */
    public static final Set<String> EXPORT_TYPES = Set.of("INSPECTION_REPORT", "TIME_REPORT");

    public static int limit(Integer asked) {
        if (asked == null || asked < 1) return DEFAULT_LIMIT;
        return Math.min(asked, MAX_LIMIT);
    }

    /** Null when the reported download type is one we log. */
    public static String exportProblem(String entityType) {
        if (entityType == null || !EXPORT_TYPES.contains(entityType)) return "That download is not logged.";
        return null;
    }
}
