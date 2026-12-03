package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

/** What a valid assessment record looks like: a skills test, a psychometric, a reference or background check. Pure rules, no database. */
public final class RecAgencyAssessmentRules {
    private RecAgencyAssessmentRules() {}

    public static final Set<String> KINDS = Set.of("SKILLS_TEST", "PSYCHOMETRIC", "REFERENCE_CHECK", "QUALIFICATION_CHECK", "CRIMINAL_CHECK",
            "CREDIT_CHECK", "MEDICAL", "OTHER");
    public static final Set<String> RESULTS = Set.of("PASS", "FAIL", "INCONCLUSIVE");
    public static final String PENDING = "PENDING", COMPLETED = "COMPLETED";
    public static final BigDecimal MAX_SCALE = new BigDecimal("100000");
    public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    public static final Set<String> FILE_EXTENSIONS = Set.of("pdf", "doc", "docx", "png", "jpg", "jpeg");

    /** The values after checking and tidying, ready to store. */
    public record Clean(String kind, String title, String provider, LocalDate assessedOn, String status, String result,
                        BigDecimal score, BigDecimal maxScore, String notes) {}

    public static Clean check(String kind, String title, String provider, LocalDate assessedOn, String status, String result,
                              BigDecimal score, BigDecimal maxScore, String notes, LocalDate today) {
        String k = upper(kind);
        if (k == null || !KINDS.contains(k)) throw new IllegalArgumentException("Pick the kind of assessment");
        String t = blankToNull(title);
        if (t == null) throw new IllegalArgumentException("Give the assessment a name, for example \"Excel test\" or \"Reference: previous manager\"");
        if (t.length() > 120) throw new IllegalArgumentException("The name is too long (120 characters at most)");
        String p = blankToNull(provider);
        if (p != null && p.length() > 120) throw new IllegalArgumentException("The provider or referee is too long (120 characters at most)");
        if (assessedOn == null) throw new IllegalArgumentException("Say when the assessment was done, or is booked for");
        String s = upper(status);
        if (!PENDING.equals(s) && !COMPLETED.equals(s)) throw new IllegalArgumentException("An assessment is pending or completed");
        if (assessedOn.isBefore(today.minusYears(30))) throw new IllegalArgumentException("That date is too long ago");
        if (assessedOn.isAfter(today.plusYears(1))) throw new IllegalArgumentException("That date is too far ahead");
        String r = upper(result);
        if (COMPLETED.equals(s)) {
            if (assessedOn.isAfter(today)) throw new IllegalArgumentException("A completed assessment cannot be dated in the future");
            if (r == null || !RESULTS.contains(r)) throw new IllegalArgumentException("Record the result: pass, fail or inconclusive");
        } else if (r != null || score != null || maxScore != null) {
            throw new IllegalArgumentException("A result and score can only be recorded once the assessment is completed");
        }
        BigDecimal sc = score, mx = maxScore;
        if (sc != null || mx != null) {
            if (sc == null || mx == null) throw new IllegalArgumentException("Give both the score and what it is out of");
            if (mx.signum() <= 0 || mx.compareTo(MAX_SCALE) > 0) throw new IllegalArgumentException("The score must be out of a number between 1 and 100000");
            if (sc.signum() < 0 || sc.compareTo(mx) > 0) throw new IllegalArgumentException("The score must be between 0 and " + mx.stripTrailingZeros().toPlainString());
            sc = sc.setScale(2, RoundingMode.HALF_UP);
            mx = mx.setScale(2, RoundingMode.HALF_UP);
        }
        String n = blankToNull(notes);
        if (n != null && n.length() > 2000) throw new IllegalArgumentException("The notes are too long (2000 characters at most)");
        return new Clean(k, t, p, assessedOn, s, r, sc, mx, n);
    }

    /** The score as a whole percentage, or null when there is none. */
    public static Integer percent(BigDecimal score, BigDecimal maxScore) {
        if (score == null || maxScore == null || maxScore.signum() <= 0) return null;
        return score.multiply(new BigDecimal("100")).divide(maxScore, 0, RoundingMode.HALF_UP).intValue();
    }

    public static void checkFile(String fileName, long sizeBytes) {
        if (sizeBytes <= 0) throw new IllegalArgumentException("Choose the result file to upload");
        if (sizeBytes > MAX_FILE_BYTES) throw new IllegalArgumentException("The file is too big (10 MB at most)");
        String ext = fileName != null && fileName.lastIndexOf('.') >= 0 ? fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!FILE_EXTENSIONS.contains(ext)) throw new IllegalArgumentException("Upload a PDF, Word document or picture (PDF, DOC, DOCX, PNG, JPG)");
    }

    private static String upper(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
