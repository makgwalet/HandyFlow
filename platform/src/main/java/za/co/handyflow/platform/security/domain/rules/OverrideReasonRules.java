package za.co.handyflow.platform.security.domain.rules;

/**
 * The written reason a supervisor must give when they override attendance: dismiss a no-show, force-close overtime, force-close a
 * device session. A blank reason was already refused; this also refuses a throwaway one ("x", "ok"), because the reason is what a
 * later reader has to go on. Pure. The same minimum is on the web screens ({@code overrideReason.ts}).
 */
public final class OverrideReasonRules {

    private OverrideReasonRules() {}

    public static final int MIN_LENGTH = 10;

    /** The reason, trimmed. @throws IllegalArgumentException if it is missing or shorter than {@link #MIN_LENGTH} characters once trimmed */
    public static String require(String reason, String what) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("A reason of at least " + MIN_LENGTH + " characters is required to " + what);
        }
        return trimmed;
    }
}
