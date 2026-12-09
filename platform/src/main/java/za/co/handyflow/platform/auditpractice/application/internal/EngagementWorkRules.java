package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Set;

/** Rules for engagement letters, time entries and budgets. Pure, so tested without Spring or a database. */
public final class EngagementWorkRules {

    private EngagementWorkRules() {}

    public static final String DRAFT = "DRAFT", ISSUED = "ISSUED", SIGNED = "SIGNED", SUPERSEDED = "SUPERSEDED";

    /** Engagement statuses in which an engagement letter may be issued and time may be logged. */
    private static final Set<String> LETTER_STATUSES = Set.of("ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING");
    private static final Set<String> TIME_STATUSES = Set.of("ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING");

    public static String letterBodyProblem(String body) {
        if (body == null || body.isBlank()) return "Write the letter";
        if (body.length() > 50_000) return "The letter is too long (50 000 characters at most)";
        return null;
    }

    /** Only a draft can be edited; once issued the text is fixed and a change needs a new version. */
    public static String letterEditProblem(String status) {
        return DRAFT.equals(status) ? null : "An issued letter cannot be changed; write a new version";
    }

    /** A different person, with an approving firm role, issues the letter; the engagement must be accepted. */
    public static String letterIssueProblem(String engagementStatus, Object author, Object issuer, java.util.Collection<String> issuerFirmRoles) {
        if (!LETTER_STATUSES.contains(engagementStatus)) return "A letter can be issued only once the engagement is accepted and still running";
        return EngagementRules.approverProblem(author, issuer, issuerFirmRoles);
    }

    public static String letterSignProblem(String status, LocalDate signedOn, String signedByName, LocalDate today) {
        if (!ISSUED.equals(status)) return "Only an issued letter can be recorded as signed";
        if (signedByName == null || signedByName.isBlank()) return "Say who signed for the client";
        if (signedOn == null) return "Give the date it was signed";
        if (signedOn.isAfter(today)) return "The signing date cannot be in the future";
        return null;
    }

    public static String hoursProblem(BigDecimal hours) {
        if (hours == null || hours.signum() <= 0) return "Hours must be more than zero";
        if (hours.compareTo(new BigDecimal("24")) > 0) return "A day has at most 24 hours";
        if (hours.scale() > 2) return "Use at most two decimals for hours";
        return null;
    }

    /** What a person has already logged that day plus the new entry may not pass 24 hours. */
    public static String dayTotalProblem(BigDecimal alreadyLogged, BigDecimal adding) {
        return alreadyLogged.add(adding).compareTo(new BigDecimal("24")) > 0 ? "That would be more than 24 hours for the day" : null;
    }

    public static String timeStatusProblem(String engagementStatus) {
        return TIME_STATUSES.contains(engagementStatus) ? null : "Time can be logged only while the engagement is accepted and running";
    }

    public static String workDateProblem(LocalDate date, LocalDate today) {
        if (date == null) return "Give the date worked";
        return date.isAfter(today) ? "The date worked cannot be in the future" : null;
    }

    public static String budgetProblem(BigDecimal hours, BigDecimal fee) {
        if (hours != null && (hours.signum() < 0 || hours.compareTo(new BigDecimal("1000000")) > 0)) return "Budget hours must be between 0 and 1 000 000";
        if (fee != null && fee.signum() < 0) return "The fee cannot be negative";
        return null;
    }

    /** Hours used as a whole percent of the budget; null when there is no budget. */
    public static Integer usedPercent(BigDecimal used, BigDecimal budget) {
        if (budget == null || budget.signum() <= 0) return null;
        return used.multiply(new BigDecimal("100")).divide(budget, 0, RoundingMode.HALF_UP).intValue();
    }
}
