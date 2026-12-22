package za.co.handyflow.platform.identity.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * A temporary lockout after repeated wrong passwords. It is off unless the owner sets a number of attempts; when it is on, that many wrong passwords within the
 * lockout period make the sign-in wait for that period, whatever password is then tried, and a correct sign-in clears the count. It never locks for good:
 * anyone can pause someone else's sign-in by guessing, so the pause is short and ends by itself. Pure.
 */
public final class LoginLockoutRules {

    private LoginLockoutRules() {}

    public static final int MIN_ATTEMPTS = 3, MAX_ATTEMPTS = 50;
    public static final int DEFAULT_MINUTES = 15, MAX_MINUTES = 1440;

    /** What is remembered about one e-mail address at one company. */
    public record State(int failed, Instant windowStart, Instant lockedUntil) {
        public static final State NONE = new State(0, null, null);
    }

    /** The number of wrong passwords that locks: 0 (off) unless between {@link #MIN_ATTEMPTS} and {@link #MAX_ATTEMPTS}. */
    public static int attempts(Integer configured) {
        return configured != null && configured >= MIN_ATTEMPTS && configured <= MAX_ATTEMPTS ? configured : 0;
    }

    /** The lockout (and counting) period in minutes: the default when missing or under one, held at a day. */
    public static int minutes(Integer configured) {
        if (configured == null || configured < 1) return DEFAULT_MINUTES;
        return Math.min(configured, MAX_MINUTES);
    }

    /** What is wrong with a company's own numbers, or null. Attempts of 0 switch the pause off for the company. */
    public static String settingProblem(Integer attempts, Integer minutes, String reason) {
        if (attempts == null || (attempts != 0 && (attempts < MIN_ATTEMPTS || attempts > MAX_ATTEMPTS)))
            return "Wrong passwords allowed: 0 (off) or between " + MIN_ATTEMPTS + " and " + MAX_ATTEMPTS + ".";
        if (minutes == null || minutes < 1 || minutes > MAX_MINUTES) return "Minutes to wait: between 1 and " + MAX_MINUTES + ".";
        return reasonProblem(reason);
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason, so it can be explained later." : null;
    }

    public static boolean locked(State s, Instant now) {
        return s != null && s.lockedUntil() != null && now.isBefore(s.lockedUntil());
    }

    /** Whole minutes still to wait, at least one while locked, otherwise 0. */
    public static int minutesLeft(State s, Instant now) {
        if (!locked(s, now)) return 0;
        long seconds = Duration.between(now, s.lockedUntil()).getSeconds();
        return (int) Math.max(1, (seconds + 59) / 60);
    }

    /** The state after one more wrong password. While locked nothing changes; a count older than the period starts again. */
    public static State onFailure(State s, Instant now, int maxAttempts, int minutes) {
        if (maxAttempts <= 0) return State.NONE;
        State cur = s == null ? State.NONE : s;
        if (locked(cur, now)) return cur;
        boolean fresh = cur.windowStart() == null || !now.isBefore(cur.windowStart().plus(Duration.ofMinutes(minutes)));
        int count = (fresh ? 0 : cur.failed()) + 1;
        Instant start = fresh ? now : cur.windowStart();
        if (count >= maxAttempts) return new State(0, null, now.plus(Duration.ofMinutes(minutes)));
        return new State(count, start, null);
    }

    public static String lockedMessage(int minutesLeft) {
        return "Too many wrong passwords. Try again in " + minutesLeft + (minutesLeft == 1 ? " minute." : " minutes.");
    }

    /** The key kept for an address at one company: trimmed, lower case, and cut to the column's size. */
    public static String key(String email) {
        String k = email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
        return k.length() > 320 ? k.substring(0, 320) : k;
    }
}
