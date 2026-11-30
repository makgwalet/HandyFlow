package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.util.Locale;

/** Phone numbers and wording for SMS payment reminders (chunk 96). Pure rules. */
public final class SmsReminderRules {

    public static final int MAX_LENGTH = 160;
    public static final int MAX_ATTEMPTS = 3;

    private SmsReminderRules() {}

    /**
     * A South African or international mobile number as +E.164, or null when it cannot be used.
     * 0821234567, 082 123 4567, 27821234567 and +27 82 123 4567 all become +27821234567. Landlines (010, 011, 012...) are not texted.
     */
    public static String toE164(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replaceAll("[\\s\\-().]", "");
        if (s.startsWith("00")) s = "+" + s.substring(2);
        String digits;
        if (s.startsWith("+")) digits = s.substring(1);
        else if (s.startsWith("0")) digits = "27" + s.substring(1);
        else digits = s;
        if (!digits.matches("\\d{8,15}")) return null;
        if (digits.startsWith("27")) {
            if (digits.length() != 11) return null;
            char first = digits.charAt(2);
            if (first != '6' && first != '7' && first != '8') return null;   // SA mobiles; 01x-05x are landlines
        }
        return "+" + digits;
    }

    /** One SMS (at most 160 characters, plain letters only so it stays a single message). The company name is shortened first. */
    public static String message(String company, String invoiceNumber, BigDecimal balance, long daysOverdue) {
        String amount = "R" + String.format(Locale.US, "%,.2f", balance == null ? BigDecimal.ZERO : balance).replace(",", " ");
        String days = daysOverdue + (daysOverdue == 1 ? " day" : " days");
        String tail = ": invoice " + plain(invoiceNumber) + " is " + days + " overdue, " + amount + " owing. Please pay or contact us.";
        String name = plain(company);
        int room = MAX_LENGTH - tail.length();
        if (room < 4) return ("Invoice " + plain(invoiceNumber) + " is " + days + " overdue, " + amount + " owing. Please pay or contact us.");
        if (name.length() > room) name = name.substring(0, Math.max(1, room - 1)).trim() + ".";
        String out = name + tail;
        return out.length() <= MAX_LENGTH ? out : out.substring(0, MAX_LENGTH);
    }

    /** Letters, digits and ordinary punctuation only: accents and symbols would turn a 160 character SMS into a 70 character one. */
    static String plain(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replaceAll("[^A-Za-z0-9 .,&'/#\\-]", "").replaceAll("\\s+", " ").trim();
    }

    /** Status after a failed attempt: still pending until the attempts are used up. */
    public static String statusAfter(int attempts) {
        return attempts >= MAX_ATTEMPTS ? "FAILED" : "PENDING";
    }

    /** Minutes to wait before attempt number attempts+1. */
    public static int delayMinutes(int attempts) {
        return attempts <= 1 ? 10 : 60;
    }
}
