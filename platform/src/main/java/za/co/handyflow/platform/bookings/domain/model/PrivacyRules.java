package za.co.handyflow.platform.bookings.domain.model;

import java.time.LocalDate;

/** Rules for exporting and removing a customer's personal details. Pure, so they can be tested. */
public final class PrivacyRules {

    private PrivacyRules() {}

    /** Only appointments that are over can have their details removed. A waiting, confirmed or under-way booking still needs them. */
    public static boolean isFinal(String status) {
        return "COMPLETED".equals(status) || "CANCELLED".equals(status) || "NO_SHOW".equals(status);
    }

    /** A retention period is empty (keep) or between 6 and 120 months. */
    public static boolean validRetention(Integer months) {
        return months == null || (months >= 6 && months <= 120);
    }

    /** Appointments on or before this day are past the retention period. */
    public static LocalDate retentionCutoff(LocalDate today, int months) {
        return today.minusMonths(months);
    }

    public static String digits(String phone) {
        return phone == null ? "" : phone.replaceAll("[^0-9]", "");
    }

    /** What two spellings of one phone number share: its last 9 digits (so 082 555 0101 and +27 82 555 0101 match). */
    public static String phoneKey(String phone) {
        String d = digits(phone);
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    /** Lower case, trimmed; empty when missing. */
    public static String email(String e) {
        return e == null ? "" : e.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Someone is found by email, by phone, or both. At least one must be usable (a phone needs 7 digits). */
    public static String lookupProblem(String email, String phone) {
        boolean hasEmail = !email(email).isEmpty();
        boolean hasPhone = digits(phone).length() >= 7;
        if (!hasEmail && !hasPhone) return "Enter the customer's email address or phone number.";
        if (hasEmail && !email(email).contains("@")) return "That email address does not look right.";
        return null;
    }

    /** t****@x.co.za, so the log shows who without keeping their details. */
    public static String maskEmail(String e) {
        String s = email(e);
        int at = s.indexOf('@');
        if (at <= 0) return "";
        return s.charAt(0) + "****" + s.substring(at);
    }

    /** ***0101 */
    public static String maskPhone(String p) {
        String d = digits(p);
        if (d.length() < 4) return "";
        return "***" + d.substring(d.length() - 4);
    }

    public static String subject(String email, String phone) {
        String e = maskEmail(email), p = maskPhone(phone);
        if (!e.isEmpty() && !p.isEmpty()) return e + " / " + p;
        return !e.isEmpty() ? e : p;
    }
}
