package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;
import java.util.List;

/**
 * Rules for testing a control (V1130). Pure logic, no database.
 * <ul>
 *   <li>A test is of DESIGN (is the control built to work) or OPERATING (did it work over the period), with a result of EFFECTIVE,
 *       PARTLY_EFFECTIVE or INEFFECTIVE.</li>
 *   <li>The date tested cannot be in the future. A retired control cannot be tested.</li>
 *   <li>Sample size and exceptions are whole numbers, never negative; exceptions cannot exceed the sample.</li>
 *   <li>A result of PARTLY_EFFECTIVE or INEFFECTIVE needs notes of at least 10 characters saying what was found.</li>
 *   <li>A control tested within the last year is CURRENT; a tested control whose latest test is older is STALE; one never tested is NEVER_TESTED.</li>
 * </ul>
 */
public final class ControlTestRules {
    private ControlTestRules() {}

    public static final List<String> TYPES = List.of("DESIGN", "OPERATING");
    public static final List<String> RESULTS = List.of("EFFECTIVE", "PARTLY_EFFECTIVE", "INEFFECTIVE");
    public static final int MIN_NOTES = 10, MAX_NOTES = 2000, STALE_AFTER_DAYS = 365;
    public static final String INVALID_CODE = "INVALID_CONTROL_TEST";

    public static String problem(String controlStatus, String type, String result, LocalDate testedOn, Integer sampleSize, Integer exceptions,
                                 String notes, LocalDate today) {
        if ("RETIRED".equals(controlStatus)) return "A retired control cannot be tested.";
        if (type == null || !TYPES.contains(type)) return "The test must be of DESIGN or OPERATING.";
        if (result == null || !RESULTS.contains(result)) return "The result must be EFFECTIVE, PARTLY_EFFECTIVE or INEFFECTIVE.";
        if (testedOn == null) return "Give the date the control was tested.";
        if (testedOn.isAfter(today)) return "The date tested cannot be in the future.";
        if (sampleSize != null && sampleSize < 0) return "The sample size cannot be negative.";
        if (exceptions != null && exceptions < 0) return "The number of exceptions cannot be negative.";
        if (exceptions != null && sampleSize != null && exceptions > sampleSize) return "There cannot be more exceptions than items in the sample.";
        String clean = notes == null ? "" : notes.trim();
        if (clean.length() > MAX_NOTES) return "The notes can be at most " + MAX_NOTES + " characters.";
        if (!"EFFECTIVE".equals(result) && clean.length() < MIN_NOTES)
            return "Say what was found (at least " + MIN_NOTES + " characters) when the control is not fully effective.";
        return null;
    }

    public static String status(LocalDate lastTestedOn, LocalDate today) {
        if (lastTestedOn == null) return "NEVER_TESTED";
        return lastTestedOn.plusDays(STALE_AFTER_DAYS).isBefore(today) ? "STALE" : "CURRENT";
    }

    /** A control counts as shown to work when its latest test found it effective or partly effective. */
    public static boolean shownToWork(String lastResult) {
        return "EFFECTIVE".equals(lastResult) || "PARTLY_EFFECTIVE".equals(lastResult);
    }
}
