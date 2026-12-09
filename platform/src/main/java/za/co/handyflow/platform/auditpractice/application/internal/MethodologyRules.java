package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Collection;
import java.util.List;

/**
 * Rules for the firm's methodology library: audit programmes and workpaper templates in versions. The firm writes its own content;
 * the words below (assertions, test types) are common audit vocabulary, not a statement of conformity with any standard.
 */
public final class MethodologyRules {

    private MethodologyRules() {}

    public static final List<String> KINDS = List.of("PROGRAMME", "WORKPAPER");
    public static final List<String> ASSERTIONS = List.of("EXISTENCE", "OCCURRENCE", "COMPLETENESS", "ACCURACY", "VALUATION", "RIGHTS_AND_OBLIGATIONS", "CUT_OFF", "CLASSIFICATION", "PRESENTATION");
    public static final List<String> TEST_TYPES = List.of("INQUIRY", "OBSERVATION", "INSPECTION", "RECALCULATION", "REPERFORMANCE", "ANALYTICAL", "CONFIRMATION", "OTHER");

    public static String kindProblem(String kind) {
        return kind != null && KINDS.contains(kind) ? null : "Kind must be one of " + String.join(", ", KINDS);
    }

    public static String procedureProblem(String title, String assertion, String testType) {
        if (title == null || title.isBlank()) return "Give the procedure a title";
        if (title.trim().length() > 200) return "The procedure title can be at most 200 characters";
        if (assertion != null && !assertion.isBlank() && !ASSERTIONS.contains(assertion)) return "Assertion must be one of " + String.join(", ", ASSERTIONS);
        if (testType != null && !testType.isBlank() && !TEST_TYPES.contains(testType)) return "Test type must be one of " + String.join(", ", TEST_TYPES);
        return null;
    }

    public static String bodyProblem(String body) {
        if (body == null || body.isBlank()) return "Write the template text";
        return body.length() > 50_000 ? "The template is too long (50 000 characters at most)" : null;
    }

    /** A version can be edited only while it is a draft. */
    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "A published version cannot be changed; start a new version";
    }

    /** A programme needs at least one procedure; a workpaper template needs its text. */
    public static String publishContentProblem(String kind, int procedures, String body) {
        if ("PROGRAMME".equals(kind)) return procedures > 0 ? null : "Add at least one procedure before publishing";
        return bodyProblem(body) == null ? null : "Write the template text before publishing";
    }

    /** A different person with an approving firm role publishes, so one person cannot write and approve their own method. */
    public static String publishApproverProblem(Object author, Object publisher, Collection<String> publisherFirmRoles) {
        return EngagementRules.approverProblem(author, publisher, publisherFirmRoles);
    }
}
