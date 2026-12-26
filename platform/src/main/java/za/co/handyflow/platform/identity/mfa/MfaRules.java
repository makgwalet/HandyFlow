package za.co.handyflow.platform.identity.mfa;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The numbers and formats of two-step sign-in. Pure. */
public final class MfaRules {

    public static final int RECOVERY_CODES = 10;
    /** Wrong codes in a row before a pause, and how long it lasts. The same as for wrong passwords. */
    public static final int ATTEMPTS = 5;
    public static final Duration PAUSE = Duration.ofMinutes(15);
    /** Between the right password and the right code. */
    public static final Duration CHALLENGE = Duration.ofMinutes(10);

    /** No 0, O, 1, I or L, because people copy these from paper. */
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private MfaRules() {}

    /** Ten different codes like "K7QMX-4RTPA": about 49 bits each. */
    public static List<String> recoveryCodes() {
        Set<String> out = new LinkedHashSet<>();
        while (out.size() < RECOVERY_CODES) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 10; i++) s.append(i == 5 ? "-" : "").append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
            out.add(s.toString());
        }
        return List.copyOf(out);
    }

    /** A recovery code as it is compared: spaces, dashes and small letters do not matter. */
    public static String plain(String code) { return code == null ? "" : code.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT); }

    /** Six digits come from the app; anything else is taken as a recovery code. */
    public static boolean fromApp(String code) { return code != null && code.replaceAll("\\s", "").matches("\\d{6}"); }

    /** From when a code is asked for. Null while nobody chose a number of days: then there is only a reminder. */
    public static Instant due(Instant graceStarted, Integer graceDays) {
        return graceStarted == null || graceDays == null || graceDays < 0 ? null : graceStarted.plus(Duration.ofDays(graceDays));
    }
}
