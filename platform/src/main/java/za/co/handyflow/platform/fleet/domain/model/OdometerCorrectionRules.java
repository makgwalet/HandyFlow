package za.co.handyflow.platform.fleet.domain.model;

/** What a manual odometer correction must satisfy. Pure so it is easy to test. */
public final class OdometerCorrectionRules {
    private OdometerCorrectionRules() {}

    public static final int MIN_REASON = 10;
    public static final int MAX_KM = 5_000_000;

    /** Null when the correction is acceptable; otherwise what is wrong. */
    public static String problem(int current, Integer corrected, String reason) {
        if (corrected == null) return "Enter the correct odometer reading.";
        if (corrected < 0) return "The odometer cannot be negative.";
        if (corrected > MAX_KM) return "That reading is beyond " + MAX_KM + " km. Check it.";
        if (corrected == current) return "That is already the recorded reading.";
        if (reason == null || reason.trim().length() < MIN_REASON)
            return "Say why it is being corrected (at least " + MIN_REASON + " characters), for example the typo or the cluster replacement.";
        return null;
    }
}
