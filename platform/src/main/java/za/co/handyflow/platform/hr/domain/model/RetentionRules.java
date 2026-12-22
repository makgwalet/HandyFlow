package za.co.handyflow.platform.hr.domain.model;

import java.time.LocalDate;

/**
 * Pure rules for how long a company keeps the identity details of people who have left.
 * Nothing is anonymised until a company sets a period, and the period is never fewer than five years. This is not legal advice:
 * the right period for a company is for its own tax and labour advisers.
 */
public final class RetentionRules {

    public static final int MIN_YEARS = 5;
    public static final int MAX_YEARS = 50;
    /** What a person is called after being anonymised. */
    public static final String FIRST_NAME = "Former";
    public static final String LAST_NAME = "Employee";

    private RetentionRules() {}

    public static String yearsProblem(Integer years) {
        if (years == null) return "Choose how many years to keep a leaver's details.";
        if (years < MIN_YEARS) return "Keep a leaver's details for at least " + MIN_YEARS + " years. Tax records are kept for 5 years.";
        if (years > MAX_YEARS) return "The period cannot be more than " + MAX_YEARS + " years.";
        return null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    /** The first day a leaver may be anonymised, or null when the company has no period or the person has no end date. */
    public static LocalDate eligibleFrom(LocalDate endDate, Integer years) {
        if (endDate == null || years == null || years < MIN_YEARS) return null;
        return endDate.plusYears(years);
    }

    /** Why this person cannot be anonymised, or null when they can. */
    public static String anonymiseProblem(String status, LocalDate endDate, Integer years, LocalDate today, boolean alreadyAnonymised) {
        if (alreadyAnonymised) return "This person has already been anonymised.";
        if (years == null) return "Set a retention period first. Until then nobody is anonymised.";
        if (!"TERMINATED".equals(status)) return "Only someone who has left can be anonymised.";
        LocalDate from = eligibleFrom(endDate, years);
        if (from == null) return "This person has no last day recorded.";
        if (today == null || today.isBefore(from)) return "Their details are kept until " + from + " (" + years + " years after they left).";
        return null;
    }
}
