package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Service-level check for one pay run. Each cut-off is a number of days before the pay date.
 * Inputs received is tracked once the bureau has opened an input period for the run's dates; until then it reports NOT_TRACKED.
 */
public final class SlaRules {
    private SlaRules() {}

    public static final String NOT_SET = "NOT_SET";
    public static final String NOT_TRACKED = "NOT_TRACKED";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";
    public static final String MET = "MET";
    public static final String BREACHED = "BREACHED";
    public static final String DUE_SOON = "DUE_SOON";
    public static final String PENDING = "PENDING";

    /** How many days ahead of a cut-off a step shows as "due soon". */
    public static final int DUE_SOON_DAYS = 1;

    public record Targets(Integer inputsDays, Integer reviewDays, Integer approvalDays) {
        public boolean any() { return inputsDays != null || reviewDays != null || approvalDays != null; }
    }

    public record Result(String inputs, String review, String approval, LocalDate reviewCutoff, LocalDate approvalCutoff) {
        public boolean breached() { return BREACHED.equals(review) || BREACHED.equals(approval) || BREACHED.equals(inputs); }
    }

    public static LocalDate cutoff(LocalDate payDate, Integer daysBefore) {
        return daysBefore == null || payDate == null ? null : payDate.minusDays(daysBefore);
    }

    /** Status of one step: {@code doneOn} is the date the step was completed, or null if it is still open. */
    public static String step(LocalDate cutoff, LocalDate doneOn, LocalDate today) {
        if (cutoff == null) return NOT_SET;
        if (doneOn != null) return doneOn.isAfter(cutoff) ? BREACHED : MET;
        if (today.isAfter(cutoff)) return BREACHED;
        long left = ChronoUnit.DAYS.between(today, cutoff);
        return left <= DUE_SOON_DAYS ? DUE_SOON : PENDING;
    }

    public static Result evaluate(LocalDate payDate, Targets t, LocalDate today, LocalDate reviewDoneOn,
                                  boolean clientApprovalRequired, LocalDate clientApprovedOn) {
        return evaluate(payDate, t, today, reviewDoneOn, clientApprovalRequired, clientApprovedOn, false, null);
    }

    /** With input tracking: {@code inputsTracked} is true when an input period exists for the run; {@code inputsDoneOn} is the date it was submitted. */
    public static Result evaluate(LocalDate payDate, Targets t, LocalDate today, LocalDate reviewDoneOn,
                                  boolean clientApprovalRequired, LocalDate clientApprovedOn,
                                  boolean inputsTracked, LocalDate inputsDoneOn) {
        LocalDate reviewCut = cutoff(payDate, t.reviewDays());
        LocalDate approvalCut = cutoff(payDate, t.approvalDays());
        String inputs = t.inputsDays() == null ? NOT_SET : !inputsTracked ? NOT_TRACKED : step(cutoff(payDate, t.inputsDays()), inputsDoneOn, today);
        String review = step(reviewCut, reviewDoneOn, today);
        String approval = !clientApprovalRequired ? NOT_APPLICABLE : step(approvalCut, clientApprovedOn, today);
        return new Result(inputs, review, approval, reviewCut, approvalCut);
    }
}
