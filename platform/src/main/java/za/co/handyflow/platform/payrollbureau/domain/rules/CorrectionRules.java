package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Corrections to pay already made: arrears owed to an employee, or an overpayment recovered from them, spread over one or more runs.
 * A guideline, not legal advice: a recovery instalment above a quarter of the employee's pay is flagged, and so is a recovery
 * without the employee's written agreement. Neither blocks the correction; the reviewer decides.
 */
public final class CorrectionRules {
    private CorrectionRules() {}

    public static final String ARREARS = "ARREARS";
    public static final String RECOVERY = "RECOVERY";
    public static final String RAISED = "RAISED";
    public static final String APPROVED = "APPROVED";
    public static final String COMPLETED = "COMPLETED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";
    public static final String PLANNED = "PLANNED";
    public static final String APPLIED = "APPLIED";

    public static final BigDecimal MAX_TOTAL = new BigDecimal("1000000");
    public static final int MAX_INSTALMENTS = 12;
    /** A recovery instalment above this share of the employee's pay is flagged. */
    public static final BigDecimal RECOVERY_SHARE = new BigDecimal("0.25");

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Why a correction cannot be raised, or null. */
    public static String raiseProblem(String kind, BigDecimal total, int instalments, String reason) {
        if (!ARREARS.equals(kind) && !RECOVERY.equals(kind)) return "A correction is either arrears to pay or an overpayment to recover.";
        if (total == null || total.signum() <= 0) return "The amount must be more than zero.";
        if (total.scale() > 2) return "The amount can have at most two decimals.";
        if (total.compareTo(MAX_TOTAL) > 0) return "The amount is too large. Check it.";
        if (instalments < 1 || instalments > MAX_INSTALMENTS) return "Spread it over 1 to " + MAX_INSTALMENTS + " pay runs.";
        if (blank(reason) || reason.trim().length() < 5) return "Say what went wrong and how the amount was worked out.";
        if (reason.trim().length() > 500) return "The reason is at most 500 characters.";
        return null;
    }

    /** Equal instalments to the cent; any remainder goes to the first ones so the total is exact. */
    public static List<BigDecimal> plan(BigDecimal total, int instalments) {
        BigDecimal base = total.divide(BigDecimal.valueOf(instalments), 2, RoundingMode.DOWN);
        BigDecimal remainder = total.subtract(base.multiply(BigDecimal.valueOf(instalments)));
        int extraCents = remainder.movePointRight(2).intValue();
        List<BigDecimal> out = new ArrayList<>();
        for (int i = 0; i < instalments; i++) out.add(i < extraCents ? base.add(new BigDecimal("0.01")) : base);
        return out;
    }

    /** Things a reviewer should know. {@code pay} is the employee's usual pay for a run, or null if unknown. */
    public static List<String> warnings(String kind, BigDecimal largestInstalment, BigDecimal pay, boolean agreementOnFile) {
        List<String> out = new ArrayList<>();
        if (!RECOVERY.equals(kind)) return out;
        if (!agreementOnFile) out.add("The employee has not agreed to this deduction in writing. Check that it is allowed before approving.");
        if (pay == null || pay.signum() <= 0) {
            out.add("There is no earlier pay to compare with, so the size of the deduction could not be checked.");
        } else if (largestInstalment.compareTo(pay.multiply(RECOVERY_SHARE)) > 0) {
            out.add("An instalment of R" + largestInstalment.setScale(2, RoundingMode.HALF_UP).toPlainString()
                    + " is more than a quarter of the employee's usual pay (R" + pay.setScale(2, RoundingMode.HALF_UP).toPlainString()
                    + "). Spread it over more runs.");
        }
        return out;
    }

    /** Why this person may not approve or reject, or null. Not the one who raised it; the client's reviewer or an administrator. */
    public static String decideProblem(String status, UUID raisedBy, UUID actor, UUID reviewerId, boolean admin) {
        if (!RAISED.equals(status)) return "This correction has already been decided.";
        if (raisedBy != null && raisedBy.equals(actor)) return "Someone other than the person who raised the correction must decide it.";
        return ReviewerRules.approvalProblem(reviewerId, actor, admin);
    }

    public static String rejectProblem(String note) {
        if (blank(note) || note.trim().length() < 5) return "Say why it is rejected.";
        if (note.trim().length() > 500) return "The reason is at most 500 characters.";
        return null;
    }

    public static String cancelProblem(String status, String note) {
        if (COMPLETED.equals(status) || REJECTED.equals(status) || CANCELLED.equals(status)) return "This correction is already " + status.toLowerCase() + ".";
        return rejectProblem(note);
    }

    /** Why an instalment cannot go on a run, or null. */
    public static String applyProblem(String correctionStatus, String instalmentStatus, boolean earlierPlanned,
                                      String runStatus, boolean runForSameClient, boolean itemAlreadyThere, boolean runAlreadyUsed) {
        if (!APPROVED.equals(correctionStatus)) return "The correction must be approved first.";
        if (!PLANNED.equals(instalmentStatus)) return "This instalment is already on a run.";
        if (earlierPlanned) return "Apply the earlier instalments first.";
        if (!"DRAFT".equals(runStatus)) return "It can only go on a draft pay run.";
        if (!runForSameClient) return "That pay run belongs to another client.";
        if (runAlreadyUsed) return "An instalment of this correction is already on that run. Use the next run.";
        if (itemAlreadyThere) return "The employee already has this kind of pay item on that run. Change it on the run instead, or use another run.";
        return null;
    }

    /** Why an applied instalment cannot be taken off, or null. Only while its run is still a draft, or if that run was reversed. */
    public static String unapplyProblem(String instalmentStatus, String runStatus) {
        if (!APPLIED.equals(instalmentStatus)) return "This instalment is not on a run.";
        if (!"DRAFT".equals(runStatus) && !"REVERSED".equals(runStatus)) return "The run has gone further, so this can no longer be taken off. Raise a new correction instead.";
        return null;
    }

    /** The pay component code a kind of correction uses. */
    public static String componentCode(String kind) { return ARREARS.equals(kind) ? "OTHER_TAXABLE" : "OTHER_DEDUCTION"; }
}
