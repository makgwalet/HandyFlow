package za.co.handyflow.platform.agriculture.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * The rules of a season budget. Pure: no database, no clock.
 * <p>
 * A budget is DRAFT (lines can change), APPROVED (locked) or SUPERSEDED (an older approved budget, kept as it was). Approving is a
 * different person's job from writing the lines; that check lives in the service. A budget is never edited once approved: a revision
 * is a new draft copied from it.
 * <p>
 * Costs and revenue are compared the way the Profitability screen counts them, so a budget line and its actual always mean the same
 * thing. The only judgement made here is "over the budget or not": no warning percentages are invented.
 */
public final class AgBudgetRules {

    private AgBudgetRules() {}

    public static final String DRAFT = "DRAFT";
    public static final String APPROVED = "APPROVED";
    public static final String SUPERSEDED = "SUPERSEDED";

    public static final String SEASON_KIND = "SEASON";
    public static final String PERIOD_KIND = "PERIOD";
    /** The longest date range a period budget may cover, in days (two years). */
    public static final int MAX_PERIOD_DAYS = 731;

    public static final String REVENUE = "REVENUE";
    public static final String RECORDED_COSTS = "RECORDED_COSTS";
    public static final String LABOUR = "LABOUR";
    public static final String EQUIPMENT = "EQUIPMENT";
    public static final String FUEL = "FUEL";
    public static final String OTHER_DIRECT = "OTHER_DIRECT";

    /** Every category, revenue first. The costs are the ones the Profitability screen adds into direct cost. */
    public static final List<String> CATEGORIES = List.of(REVENUE, RECORDED_COSTS, LABOUR, EQUIPMENT, FUEL, OTHER_DIRECT);

    public static final int MAX_LINES = 400;
    public static final int MAX_NAME = 200;
    public static final int MAX_NOTES = 1000;
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

    public enum Action { EDIT_LINES, APPROVE, REVISE, DELETE }

    /** Throws IllegalStateException (409) when the budget's state does not allow the action. */
    public static void require(String status, Action action) {
        boolean ok = switch (action) {
            case EDIT_LINES, APPROVE, DELETE -> DRAFT.equals(status);
            case REVISE -> APPROVED.equals(status);
        };
        if (ok) return;
        String why = switch (status == null ? "" : status) {
            case APPROVED -> "An approved budget is locked. Revise it to make a new draft.";
            case SUPERSEDED -> "This budget was replaced by a newer approved one and no longer changes.";
            case DRAFT -> "Only an approved budget can be revised.";
            default -> "This budget is not in a state that allows that.";
        };
        throw new IllegalStateException(why);
    }

    /**
     * Which kind of budget the input asks for: a season (a season id and no dates) or a period (both dates and no season).
     * A period starts on or before it ends and covers at most {@value #MAX_PERIOD_DAYS} days.
     */
    public static String kindOf(Object seasonId, java.time.LocalDate start, java.time.LocalDate end) {
        if (seasonId != null) {
            if (start != null || end != null) throw new IllegalArgumentException("Pick a season or a date range, not both");
            return SEASON_KIND;
        }
        if (start == null || end == null) throw new IllegalArgumentException("Pick a season, or give the start and end dates");
        if (end.isBefore(start)) throw new IllegalArgumentException("The end date cannot be before the start date");
        if (java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1 > MAX_PERIOD_DAYS)
            throw new IllegalArgumentException("A date range can cover at most " + MAX_PERIOD_DAYS + " days");
        return PERIOD_KIND;
    }

    public static String category(String value) {
        String c = value == null ? "" : value.trim().toUpperCase();
        if (!CATEGORIES.contains(c)) throw new IllegalArgumentException("Pick one of: " + String.join(", ", CATEGORIES));
        return c;
    }

    public static boolean isCost(String category) { return !REVENUE.equals(category); }

    public static String name(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) throw new IllegalArgumentException("Give the budget a name");
        if (v.length() > MAX_NAME) throw new IllegalArgumentException("The name can be at most " + MAX_NAME + " characters");
        return v;
    }

    public static String notes(String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        if (v.length() > MAX_NOTES) throw new IllegalArgumentException("Notes can be at most " + MAX_NOTES + " characters");
        return v;
    }

    /** An amount of money, never negative, two decimals. Zero is allowed (it says "I plan to spend nothing here"). */
    public static BigDecimal amount(BigDecimal value) {
        if (value == null) throw new IllegalArgumentException("Enter an amount");
        BigDecimal v = value.setScale(2, RoundingMode.HALF_UP);
        if (v.signum() < 0) throw new IllegalArgumentException("An amount cannot be negative");
        if (v.compareTo(MAX_AMOUNT) > 0) throw new IllegalArgumentException("That amount is too large");
        return v;
    }

    public static void requireLineCount(int n) {
        if (n > MAX_LINES) throw new IllegalArgumentException("A budget can have at most " + MAX_LINES + " lines");
    }

    // ── comparing a line with what happened ───────────────────────────────

    public static final String WITHIN = "WITHIN";          // a cost at or under its budget; or revenue that reached its plan
    public static final String OVER = "OVER";              // a cost above its budget
    public static final String BELOW_PLAN = "BELOW_PLAN";  // revenue under its plan so far
    public static final String NOT_BUDGETED = "NOT_BUDGETED"; // money happened where no line was written
    public static final String NOTHING = "NOTHING";        // no line and no money

    /**
     * @param difference actual minus budget (for a cost a positive figure means overspent; for revenue a negative figure means behind plan)
     * @param percent    actual as a percentage of budget, one decimal; null when there is no budget amount to compare with
     */
    public record Variance(BigDecimal budget, BigDecimal actual, BigDecimal difference, BigDecimal percent, String state) {}

    /** {@code budget} is null when no line was written. */
    public static Variance compare(String category, BigDecimal budget, BigDecimal actual) {
        BigDecimal a = (actual == null ? BigDecimal.ZERO : actual).setScale(2, RoundingMode.HALF_UP);
        BigDecimal b = budget == null ? null : budget.setScale(2, RoundingMode.HALF_UP);
        BigDecimal diff = a.subtract(b == null ? BigDecimal.ZERO : b);
        BigDecimal pct = (b != null && b.signum() > 0) ? a.multiply(BigDecimal.valueOf(100)).divide(b, 1, RoundingMode.HALF_UP) : null;
        String state;
        if (b == null) state = a.signum() == 0 ? NOTHING : NOT_BUDGETED;
        else if (isCost(category)) state = a.compareTo(b) > 0 ? OVER : WITHIN;
        else state = a.compareTo(b) < 0 ? BELOW_PLAN : WITHIN;
        return new Variance(b, a, diff, pct, state);
    }
}
