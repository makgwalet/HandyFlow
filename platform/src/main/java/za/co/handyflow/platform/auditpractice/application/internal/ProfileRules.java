package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.YearMonth;
import java.util.List;

/** Rules for the client and engagement profile. Pure, so they are tested without Spring or a database. */
public final class ProfileRules {

    private ProfileRules() {}

    public static final List<String> FRAMEWORKS = List.of("IFRS", "IFRS_SME", "GRAP", "OTHER");

    /** Blank means "not recorded". */
    public static String frameworkProblem(String framework) {
        if (framework == null || framework.isBlank()) return null;
        return FRAMEWORKS.contains(framework) ? null : "Reporting framework must be one of " + String.join(", ", FRAMEWORKS);
    }

    /** Month and day go together. 29 February is allowed because a year-end can be the last day of February. */
    public static String yearEndProblem(Integer month, Integer day) {
        if (month == null && day == null) return null;
        if (month == null || day == null) return "Give both the month and the day of the year-end, or neither";
        if (month < 1 || month > 12) return "The year-end month must be 1 to 12";
        int max = YearMonth.of(2024, month).lengthOfMonth();
        if (day < 1 || day > max) return "That month has " + max + " days at most";
        return null;
    }

    public static String firstAuditYearProblem(Integer year, int currentYear) {
        if (year == null) return null;
        if (year < 1900 || year > currentYear + 1) return "The first audit year must be between 1900 and " + (currentYear + 1);
        return null;
    }

    public static String textProblem(String what, String value, int max) {
        if (value != null && value.trim().length() > max) return "The " + what + " can be at most " + max + " characters";
        return null;
    }

    public static String clientProblem(String framework, Integer month, Integer day, Integer firstYear, int currentYear,
                                       String previousAuditor, String taxNo, String vatNo, String address) {
        String p = frameworkProblem(framework);
        if (p == null) p = yearEndProblem(month, day);
        if (p == null) p = firstAuditYearProblem(firstYear, currentYear);
        if (p == null) p = textProblem("previous auditor", previousAuditor, 200);
        if (p == null) p = textProblem("tax number", taxNo, 40);
        if (p == null) p = textProblem("VAT number", vatNo, 40);
        if (p == null) p = textProblem("address", address, 500);
        return p;
    }

    public static String engagementProblem(String framework, String note) {
        String p = frameworkProblem(framework);
        return p != null ? p : textProblem("note", note, 500);
    }

    /** The engagement's own value when it has one, otherwise the client's. */
    public static <T> T effective(T engagementValue, T clientValue) {
        return engagementValue != null ? engagementValue : clientValue;
    }
}
