package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The money rules of a progress claim, kept free of Spring so they are tested alone.
 * A claim states, for each contract line, how much of it is complete in total so far (cumulative). What is due this time is
 * the difference from the last claim, after retention.
 */
public final class ClaimRules {

    private ClaimRules() {}

    /** One contract line as a claim sees it. */
    public record LineInput(UUID lineId, int lineNumber, BigDecimal contractAmount, BigDecimal previousCumulative, BigDecimal cumulative) {}

    /** The figures of a claim. {@code due} is what this claim asks for, before VAT. */
    public record Totals(BigDecimal gross, BigDecimal retention, BigDecimal net, BigDecimal due) {}

    public static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    /** Null when the retention percentage is usable. */
    public static String retentionProblem(BigDecimal pct) {
        if (pct == null) return null;
        if (pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) return "Retention must be between 0 and 100 %";
        return null;
    }

    /** What is wrong with the cumulative amounts: below zero, above the line's contract amount, or below what was claimed before. */
    public static List<String> lineProblems(List<LineInput> lines) {
        List<String> out = new ArrayList<>();
        for (LineInput l : lines) {
            BigDecimal c = money(l.cumulative()), prev = money(l.previousCumulative()), max = money(l.contractAmount());
            if (c.signum() < 0) out.add("Line " + l.lineNumber() + ": the amount complete cannot be below zero");
            else if (c.compareTo(max) > 0) out.add("Line " + l.lineNumber() + ": more than the contract amount of R " + max.toPlainString());
            else if (c.compareTo(prev) < 0) out.add("Line " + l.lineNumber() + ": less than the R " + prev.toPlainString() + " already claimed");
        }
        return out;
    }

    /** Gross to date, retention to date, net to date, and what this claim asks for after the previous claim's net. */
    public static Totals compute(List<LineInput> lines, BigDecimal retentionPct, BigDecimal previousNetToDate) {
        BigDecimal gross = BigDecimal.ZERO;
        for (LineInput l : lines) gross = gross.add(money(l.cumulative()));
        gross = money(gross);
        BigDecimal pct = retentionPct == null ? BigDecimal.ZERO : retentionPct;
        BigDecimal retention = money(gross.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
        BigDecimal net = money(gross.subtract(retention));
        BigDecimal due = money(net.subtract(money(previousNetToDate)));
        return new Totals(gross, retention, net, due);
    }

    /** Null when a claim in this state with these totals can be sent; otherwise why not. */
    public static String submitProblem(String status, Totals totals) {
        if (!"DRAFT".equals(status)) return "Only a draft claim can be submitted";
        if (totals.gross().signum() <= 0) return "Nothing is claimed yet: enter the amount complete on at least one line";
        if (totals.due().signum() < 0) return "This claim would be below the previous one; check the retention and the amounts";
        return null;
    }

    /** Null when the contract line may be cut to {@code newAmount}: never below what any claim already counts. */
    public static String reduceProblem(BigDecimal newAmount, BigDecimal highestClaimed) {
        if (newAmount == null || newAmount.signum() < 0) return "The amount cannot be below zero";
        if (money(newAmount).compareTo(money(highestClaimed)) < 0)
            return "Claims already count R " + money(highestClaimed).toPlainString() + " on this line";
        return null;
    }
}
