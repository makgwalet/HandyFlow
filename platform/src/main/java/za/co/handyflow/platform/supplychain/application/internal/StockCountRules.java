package za.co.handyflow.platform.supplychain.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * SC1: the rules of a stock count and its variance approval, with no Spring and no database (owner decisions OD-07 and OD-09).
 * Nothing here is wired to any screen, route or table yet; later slices call it.
 * <ul>
 *   <li>A variance whose absolute value at valuation cost is at or above the threshold (R500 unless the business sets another) needs a manager.</li>
 *   <li>Suspected theft, suspected fraud, a controlled item, or the same item varying in each of the last counts need a manager at any value.</li>
 *   <li>The counter cannot approve their own count. A rejected variance never changes stock.</li>
 *   <li>An adjustment adds the variance to what is on hand now; it never sets the quantity to the counted figure, so a sale made while counting is kept.</li>
 *   <li>A blind count hides the expected quantity from the counter until the count is submitted.</li>
 * </ul>
 */
public final class StockCountRules {

    private StockCountRules() {}

    // Count status
    public static final String DRAFT = "DRAFT", SUBMITTED = "SUBMITTED", CLOSED = "CLOSED", CANCELLED = "CANCELLED";
    // Line status
    public static final String COUNTED = "COUNTED", NO_VARIANCE = "NO_VARIANCE", AUTO_ACCEPTED = "AUTO_ACCEPTED",
            NEEDS_REVIEW = "NEEDS_REVIEW", APPROVED = "APPROVED", REJECTED_INVESTIGATE = "REJECTED_INVESTIGATE";
    // Why a line needs review
    public static final String HIGH_VALUE = "HIGH_VALUE", SUSPECTED_THEFT = "SUSPECTED_THEFT", SUSPECTED_FRAUD = "SUSPECTED_FRAUD",
            CONTROLLED_ITEM = "CONTROLLED_ITEM", REPEATED_VARIANCE = "REPEATED_VARIANCE", VALUE_UNKNOWN = "VALUE_UNKNOWN";

    public static final BigDecimal DEFAULT_THRESHOLD = new BigDecimal("500.00");
    public static final int DEFAULT_REPEAT_COUNTS = 3;

    /** The reasons a counter may give for a variance. The two suspected ones always need a manager. */
    public static final Set<String> REASON_CODES =
            Set.of("MISCOUNT", "DAMAGED", "EXPIRED", "RECEIVING_ERROR", SUSPECTED_THEFT, SUSPECTED_FRAUD, "OTHER");

    /** Recorded when a blind counter gave no reason: "no specific reason given". */
    public static final String OTHER = "OTHER";

    public static boolean isReason(String code) { return code != null && REASON_CODES.contains(code); }

    /** Null when the threshold is usable: a number, never below zero. */
    public static String thresholdProblem(BigDecimal threshold) {
        if (threshold == null) return "A threshold is needed";
        if (threshold.signum() < 0) return "The threshold cannot be below zero";
        return null;
    }

    /** Counted minus expected: negative is a shortage. Both quantities must be present and not negative. */
    public static BigDecimal variance(BigDecimal counted, BigDecimal expected) {
        if (counted == null || expected == null) throw new IllegalArgumentException("Counted and expected quantities are needed");
        if (counted.signum() < 0 || expected.signum() < 0) throw new IllegalArgumentException("Quantities cannot be negative");
        return counted.subtract(expected);
    }

    /** The signed value of a variance at the snapshot cost, in cents. Null when no cost is known: nothing is guessed. */
    public static BigDecimal amount(BigDecimal variance, BigDecimal unitCost) {
        if (variance == null || unitCost == null) return null;
        return variance.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * True when the item varied in this count and in each of the {@code n - 1} counts before it.
     * {@code earlierHadVariance} lists the earlier counts of this item, newest first. Fewer earlier counts than needed is not "repeated".
     */
    public static boolean repeated(boolean variedNow, List<Boolean> earlierHadVariance, int n) {
        if (n < 1 || !variedNow) return false;
        if (earlierHadVariance == null || earlierHadVariance.size() < n - 1) return false;
        for (int i = 0; i < n - 1; i++) if (!Boolean.TRUE.equals(earlierHadVariance.get(i))) return false;
        return true;
    }

    public record Decision(String lineStatus, List<String> reasons) {
        public boolean needsReview() { return NEEDS_REVIEW.equals(lineStatus); }
    }

    /**
     * What happens to a counted line. A zero variance needs nothing. A variance needs review for any reason below; otherwise it is accepted
     * and applied at submit. A variance with no known cost cannot be valued, so it goes to a manager rather than being waved through.
     */
    public static Decision decide(BigDecimal variance, BigDecimal amount, BigDecimal threshold, String reasonCode,
                                  boolean controlled, boolean repeatedVariance) {
        if (variance == null || variance.signum() == 0) return new Decision(NO_VARIANCE, List.of());
        List<String> why = new ArrayList<>();
        if (amount == null) why.add(VALUE_UNKNOWN);
        else if (amount.abs().compareTo(threshold) >= 0) why.add(HIGH_VALUE);
        if (SUSPECTED_THEFT.equals(reasonCode)) why.add(SUSPECTED_THEFT);
        if (SUSPECTED_FRAUD.equals(reasonCode)) why.add(SUSPECTED_FRAUD);
        if (controlled) why.add(CONTROLLED_ITEM);
        if (repeatedVariance) why.add(REPEATED_VARIANCE);
        return why.isEmpty() ? new Decision(AUTO_ACCEPTED, List.of()) : new Decision(NEEDS_REVIEW, List.copyOf(why));
    }

    /** A reason is required for any variance, so a manager is never asked to review an unexplained number. Null when fine. */
    public static String reasonProblem(BigDecimal variance, String reasonCode) {
        if (variance == null || variance.signum() == 0) return null;
        if (reasonCode == null || reasonCode.isBlank()) return "Give a reason for the difference";
        return isReason(reasonCode) ? null : "That reason is not one of the allowed reasons";
    }

    /**
     * Null when this person may approve or reject. They need the permission, and they must not be the person who counted.
     * There is no one-person exception here: owner decision, Q12 default. A business with one person cannot approve a count that needs review
     * until a second person holds the permission.
     */
    public static String reviewerProblem(UUID reviewer, UUID counter, boolean hasApprovePermission) {
        if (!hasApprovePermission) return "You do not have permission to approve counts";
        if (reviewer == null) return "A reviewer is needed";
        if (reviewer.equals(counter)) return "You counted this, so someone else must approve it";
        return null;
    }

    /** Null when a rejection has the note it needs. */
    public static String rejectionProblem(String note) {
        return note == null || note.isBlank() ? "Say why the difference is rejected" : null;
    }

    /**
     * The new quantity on hand after an approved variance: what is on hand now plus the variance.
     * Never "set to the counted figure", which would erase a sale made after the snapshot was taken.
     */
    public static BigDecimal adjustedQuantity(BigDecimal onHandNow, BigDecimal variance) {
        return onHandNow.add(variance);
    }

    /** Null when the adjustment can be applied. A shortage larger than what is now on hand means stock moved since the snapshot: recount. */
    public static String applyProblem(BigDecimal onHandNow, BigDecimal variance, boolean alreadyApplied) {
        if (alreadyApplied) return "This difference has already been applied";
        if (adjustedQuantity(onHandNow, variance).signum() < 0)
            return "Stock has moved since this was counted, so the shortage is now larger than what is on hand. Count this item again.";
        return null;
    }

    static final String OPENING_REFUSED =
            "This item already has stock history, so its quantity cannot be set here. Correct it with a stock count, or add stock with a goods receipt.";

    /**
     * SC6: the opening-stock call may set a quantity only on a stock record that has never had a movement. With history, a quantity changes
     * only through a receipt, a sale, a transfer or a count, so the count's approval rule cannot be walked around. Setting reorder levels or a bin
     * with the quantity unchanged is always allowed. Null when the call may go ahead.
     */
    public static String openingStockProblem(boolean hasMovements, java.math.BigDecimal quantityChange) {
        if (quantityChange == null || quantityChange.signum() == 0) return null;
        return hasMovements ? OPENING_REFUSED : null;
    }

    /** Whether the counter may see the expected quantity and the variance. Blind counts hide them from anyone but a reviewer until submitted. */
    public static boolean showsExpected(boolean blind, String countStatus, boolean isReviewer) {
        if (!blind) return true;
        if (isReviewer) return true;
        return !DRAFT.equals(countStatus);
    }

    /** What a count becomes when submitted: closed at once when no line needs a manager, otherwise it waits. */
    public static String statusAfterSubmit(List<Decision> decisions) {
        return decisions.stream().anyMatch(Decision::needsReview) ? SUBMITTED : CLOSED;
    }

    /** What a count becomes after a review step: closed only when no line is still waiting. A rejected line is closed for the count; the item stays on the investigation list. */
    public static String statusAfterReview(List<String> lineStatuses) {
        return lineStatuses.stream().anyMatch(NEEDS_REVIEW::equals) ? SUBMITTED : CLOSED;
    }
}
