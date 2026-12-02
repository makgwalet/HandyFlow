package za.co.handyflow.platform.usage.application.internal;

/** Small pure rules for Desk usage. */
public final class DeskUsageRules {

    public static final String AGENTS = "DESK_AGENTS", TICKETS = "DESK_TICKETS", STORAGE_MB = "DESK_STORAGE_MB",
            KB_ARTICLES = "DESK_KB_ARTICLES", AUTOMATIONS = "DESK_AUTOMATIONS", API_CALLS = "DESK_API_CALLS";

    private static final long MB = 1024L * 1024L;

    private DeskUsageRules() {}

    /** Whole megabytes, rounded up, so a few bytes still count as 1 MB and the meter never under-reports. */
    public static long megabytesUp(long bytes) {
        return bytes <= 0 ? 0 : (bytes + MB - 1) / MB;
    }

    /** True when adding {@code add} bytes to {@code usedBytes} stays within the limit (MB); no limit always allows. */
    public static boolean storageAllows(long usedBytes, long add, Integer limitMb) {
        if (limitMb == null || limitMb <= 0) return true;
        return usedBytes + Math.max(add, 0) <= limitMb * MB;
    }

    /** Rolling out to named companies first: a blank list means everyone. */
    public static boolean inRollout(String tenantsCsv, String tenantId) {
        if (tenantsCsv == null || tenantsCsv.isBlank()) return true;
        for (String s : tenantsCsv.split(",")) if (s.trim().equals(tenantId)) return true;
        return false;
    }
}
