package za.co.handyflow.platform.notifications.application.internal.channel;

/** Turns the in-app path a notification points to into a link that works from an email. Pure. */
public final class EmailLinkRules {

    private EmailLinkRules() {}

    /** An http(s) address is kept; a path such as /facilities/work-orders/1 gets the site address in front; blank gives null. */
    public static String absoluteUrl(String base, String path) {
        if (path == null || path.isBlank()) return null;
        String p = path.trim();
        String lower = p.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) return p;
        if (base == null || base.isBlank()) return null;
        String b = base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b + (p.startsWith("/") ? p : "/" + p);
    }
}
