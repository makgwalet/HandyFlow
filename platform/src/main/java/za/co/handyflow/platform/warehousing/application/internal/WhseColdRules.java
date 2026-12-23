package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/** Cold-chain: limits, readings and what counts as an excursion. Pure, no database. */
public final class WhseColdRules {
    private WhseColdRules() {}

    public static final BigDecimal LOWEST = new BigDecimal("-80");
    public static final BigDecimal HIGHEST = new BigDecimal("60");
    /** A reading may be typed in up to this long after it was taken. */
    public static final Duration BACK_ENTRY = Duration.ofDays(31);
    /** A little allowance for a slightly fast clock. */
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private static void checkTemp(BigDecimal c, String what) {
        if (c.compareTo(LOWEST) < 0 || c.compareTo(HIGHEST) > 0) throw new IllegalArgumentException(what + " must be between -80 and 60 degrees.");
        if (c.stripTrailingZeros().scale() > 1) throw new IllegalArgumentException(what + " can have at most one decimal.");
    }

    /** Either limit may be left out, not both; the lowest must be below the highest. */
    public static void checkLimits(BigDecimal min, BigDecimal max) {
        if (min == null && max == null) throw new IllegalArgumentException("Give a lowest limit, a highest limit, or both.");
        if (min != null) checkTemp(min, "The lowest limit");
        if (max != null) checkTemp(max, "The highest limit");
        if (min != null && max != null && min.compareTo(max) >= 0) throw new IllegalArgumentException("The lowest limit must be below the highest.");
    }

    public static void checkReading(BigDecimal c) {
        if (c == null) throw new IllegalArgumentException("Give the temperature.");
        checkTemp(c, "The temperature");
    }

    public static void checkReadAt(Instant readAt, Instant now) {
        if (readAt.isAfter(now.plus(CLOCK_SKEW))) throw new IllegalArgumentException("The time of the reading cannot be in the future.");
        if (readAt.isBefore(now.minus(BACK_ENTRY))) throw new IllegalArgumentException("A reading can be typed in up to 31 days after it was taken.");
    }

    public static void checkNote(String note, String what) {
        if (note != null && note.strip().length() > 300) throw new IllegalArgumentException(what + " can be at most 300 characters.");
    }

    public static void checkAckNote(String note) {
        String n = note == null ? "" : note.strip();
        if (n.length() < 5) throw new IllegalArgumentException("Say what was done, in at least 5 characters.");
        if (n.length() > 300) throw new IllegalArgumentException("The note can be at most 300 characters.");
    }

    /** OK inside the limits (a reading exactly on a limit is inside), LOW or HIGH outside, UNCHECKED when the location has no limits. */
    public static String classify(BigDecimal c, BigDecimal min, BigDecimal max) {
        if (min == null && max == null) return "UNCHECKED";
        if (min != null && c.compareTo(min) < 0) return "LOW";
        if (max != null && c.compareTo(max) > 0) return "HIGH";
        return "OK";
    }

    public static boolean isExcursion(String result) { return "LOW".equals(result) || "HIGH".equals(result); }
}
