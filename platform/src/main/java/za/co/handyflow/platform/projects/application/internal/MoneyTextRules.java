package za.co.handyflow.platform.projects.application.internal;

import java.util.regex.Pattern;

/**
 * Free text written by people ("approved, R 250 000 over budget") can carry rand amounts. For people without
 * cost access the amounts are replaced; the sentence stays readable. Catches R / ZAR / "rand" amounts with
 * spaces, commas, dots and k / m / million suffixes. Plain numbers with no currency (3 days, 12 people) are left alone.
 */
public final class MoneyTextRules {
    private MoneyTextRules() {}

    public static final String HIDDEN = "[amount hidden]";

    private static final Pattern PREFIXED = Pattern.compile(
            "(?i)(?<![\\p{L}\\d])(?:ZAR|R)\\s?-?(\\d(?:[\\d\\s.,\u00a0]*\\d)?)(\\s?(?:k|m|bn|million|billion|thousand)\\b)?");
    private static final Pattern SUFFIXED = Pattern.compile(
            "(?i)(?<![\\p{L}\\d])\\d(?:[\\d\\s.,\u00a0]*\\d)?\\s?(?:rand|rands|ZAR)\\b");

    public static String mask(String text) {
        if (text == null || text.isEmpty()) return text;
        // "R2" or "R12" is more likely a room or grid reference than money: need 3+ digits, a thousands/decimal separator or a k/m suffix.
        String t = PREFIXED.matcher(text).replaceAll(m -> {
            String num = m.group(1);
            int digits = num.replaceAll("\\D", "").length();
            boolean looksLikeMoney = digits >= 3 || num.length() > digits || m.group(2) != null;
            return looksLikeMoney ? HIDDEN : java.util.regex.Matcher.quoteReplacement(m.group());
        });
        return SUFFIXED.matcher(t).replaceAll(HIDDEN);
    }
}
