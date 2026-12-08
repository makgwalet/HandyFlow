package za.co.handyflow.platform.fleet.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Locale;

/** Pure rules for issuing a logbook: what may be issued, the check code and the file name. */
public final class LogbookIssueRules {

    /** A logbook covers a tax year; two years is the most the screen ever asks for. */
    public static final int MAX_PERIOD_DAYS = 731;

    private LogbookIssueRules() {}

    /** The reason this logbook cannot be issued, or null. */
    public static String problem(int tripCount, LocalDate from, LocalDate to) {
        if (from != null && to != null) {
            if (to.isBefore(from)) return "The end date cannot be before the start date.";
            if (to.toEpochDay() - from.toEpochDay() > MAX_PERIOD_DAYS) return "A logbook can cover at most two years.";
        }
        if (tripCount <= 0) return "There are no completed trips in this period, so there is nothing to issue.";
        return null;
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The first twelve characters, grouped in fours, in capitals: short enough to read out or compare by eye. */
    public static String checkCode(String sha256) {
        String s = sha256.substring(0, Math.min(12, sha256.length())).toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i += 4) {
            if (i > 0) sb.append('-');
            sb.append(s, i, Math.min(i + 4, s.length()));
        }
        return sb.toString();
    }

    /** e.g. LOG-2027-ABC123MP_2026-03-01_to_2027-02-28.pdf; the document number is already limited to letters, digits and dashes. */
    public static String fileName(String documentNumber, LocalDate from, LocalDate to) {
        String base = documentNumber.replaceAll("[^A-Za-z0-9-]", "");
        return base + "_" + from + "_to_" + to + ".pdf";
    }

    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
