package za.co.handyflow.platform.shared.email;

import java.util.regex.Pattern;

/**
 * Who a customer email appears to come from. The mail still goes out through HandyFlow's own authenticated address (so SPF and DKIM
 * pass), but the customer sees the tenant's name and replies reach the tenant.
 */
public final class SenderIdentity {

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+$");
    private static final int MAX_NAME = 60;

    private SenderIdentity() {}

    /** {@code "<Company> via HandyFlow"}; header-unsafe characters removed; the company is shortened rather than the suffix. */
    public static String displayName(String company, String platformName) {
        String platform = platformName == null || platformName.isBlank() ? "HandyFlow" : platformName.trim();
        String c = company == null ? "" : company.replaceAll("[\\r\\n\\t\"<>@,;:\\\\]", " ").replaceAll("\\s+", " ").trim();
        if (c.isEmpty()) return platform;
        String suffix = " via " + platform;
        int room = MAX_NAME - suffix.length();
        if (c.length() > room) c = c.substring(0, Math.max(1, room - 1)).trim() + "…";
        return c + suffix;
    }

    /** The address replies should go to: the first usable one given, or null (then replies go to the platform address). */
    public static String replyTo(String... candidates) {
        if (candidates == null) return null;
        for (String c : candidates) {
            if (c == null) continue;
            String t = c.trim();
            if (t.length() <= 254 && EMAIL.matcher(t).matches()) return t;
        }
        return null;
    }

    /** A subject line cannot carry line breaks (header injection from a customer or company name); length is capped. */
    public static String subject(String raw) {
        String t = raw == null ? "" : raw.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s+", " ").trim();
        return t.length() > 200 ? t.substring(0, 199) + "\u2026" : t;
    }
}
