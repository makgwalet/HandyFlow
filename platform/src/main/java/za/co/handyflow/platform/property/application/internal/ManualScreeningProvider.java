package za.co.handyflow.platform.property.application.internal;

import org.springframework.stereotype.Component;

/** Staff ran the check on the bureau's own site and type in the score and report number. A score of 650 and above passes, 550 to 649 is reviewed. */
@Component
public class ManualScreeningProvider implements ScreeningProvider {
    @Override public String key() { return "MANUAL"; }
    @Override public String label() { return "Entered by hand (from the bureau's site)"; }

    @Override
    public Result run(Request r) {
        Integer score = null;
        try { if (r.manualScore() != null && !r.manualScore().isBlank()) score = Integer.parseInt(r.manualScore().trim()); } catch (NumberFormatException ignored) { /* handled below */ }
        if (score == null || score < 0 || score > 1000) throw new IllegalArgumentException("Enter the bureau's score (0 to 1000).");
        String outcome = score >= 650 ? "PASS" : score >= 550 ? "REVIEW" : "FAIL";
        return new Result(score, outcome, r.manualReportRef(), null);
    }
}
