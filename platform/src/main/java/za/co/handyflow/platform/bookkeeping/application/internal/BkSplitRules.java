package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for booking one bank line over several accounts (a split). The parts must add up to the bank line exactly, so nothing is rounded or balanced
 * for the person. The first problem found, in plain words, or null when the split may go ahead.
 */
public final class BkSplitRules {
    private BkSplitRules() {}

    public static final int MAX_PARTS = 20;

    public record Part(UUID accountId, BigDecimal amount) {}

    public static String problem(BigDecimal lineAmount, UUID bankChartAccount, boolean alreadyReconciled, List<Part> parts) {
        if (bankChartAccount == null) return "This bank account is not tied to an account in the chart yet.";
        if (alreadyReconciled) return "This line is already matched. Remove the match first.";
        if (parts == null || parts.size() < 2) return "A split needs at least two parts. To book the whole line to one account, use Book to account.";
        if (parts.size() > MAX_PARTS) return "A split can have at most " + MAX_PARTS + " parts.";
        BigDecimal total = BigDecimal.ZERO;
        Set<UUID> seen = new HashSet<>();
        int n = 0;
        for (Part p : parts) {
            n++;
            if (p == null || p.accountId() == null) return "Part " + n + " has no account.";
            if (p.accountId().equals(bankChartAccount)) return "Part " + n + " is on the bank account itself. Choose the account the money was for.";
            if (p.amount() == null || p.amount().signum() <= 0) return "Part " + n + " needs an amount above zero.";
            if (p.amount().stripTrailingZeros().scale() > 2) return "Part " + n + " has more than two decimal places.";
            total = total.add(p.amount());
            seen.add(p.accountId());
        }
        if (total.compareTo(lineAmount) != 0) {
            BigDecimal diff = lineAmount.subtract(total);
            return "The parts add up to " + total.toPlainString() + " but the bank line is " + lineAmount.toPlainString() + ". "
                    + (diff.signum() > 0 ? diff.toPlainString() + " is still unallocated." : diff.negate().toPlainString() + " too much has been allocated.");
        }
        return null;
    }
}
