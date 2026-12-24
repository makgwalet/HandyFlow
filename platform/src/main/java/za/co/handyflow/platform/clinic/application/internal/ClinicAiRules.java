package za.co.handyflow.platform.clinic.application.internal;

import java.time.Instant;

/** What may be sent to an AI provider about a lab result, and what is said when AI is off. Pure, no database. */
public final class ClinicAiRules {
    private ClinicAiRules() {}

    public static final String OFF_MESSAGE = "AI help with lab results is switched off for this practice. A practice administrator can switch it on in the Clinic settings.";

    /**
     * The text sent to the AI provider. It holds the lab source, the collection time and the result values only:
     * never the patient's name, ID, contact details or the uploaded file's name (a file name can carry a name).
     */
    public static String labPrompt(String source, Instant collectedAt, String resultsText) {
        return """
                You are a clinical assistant helping a South African doctor understand lab results.
                Write a clear, plain-language interpretation of these lab results for the doctor's review.
                Highlight any abnormal values and their clinical significance. Be concise (3-5 sentences max).
                Do NOT give treatment recommendations — just interpret the findings.

                Lab source: %s
                %s
                Results:
                %s
                """.formatted(source == null ? "Unknown" : source, collectedAt == null ? "" : "Collected: " + collectedAt, resultsText == null ? "" : resultsText);
    }

    /** The results text when no values were read from the file: says so, and never names the file. */
    public static final String NO_VALUES_TEXT = "No values could be read from the uploaded file.";
}
