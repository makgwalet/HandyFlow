package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.util.List;

/** Pure rules for the trust ledger, kept free of Spring and the database so they can be tested on their own. */
public final class CollAgencyTrustRules {

    private CollAgencyTrustRules() {}

    /** Why a receipt cannot be recorded, or null when it can. A blank reference is allowed; a reference already used for this client is not. */
    public static String duplicateReferenceProblem(String reference, boolean alreadyUsedForClient) {
        if (reference == null || reference.isBlank()) return null;
        if (alreadyUsedForClient) {
            return "A payment with reference \"" + reference.trim() + "\" has already been recorded for this client. "
                    + "Use a different reference, or reverse the earlier receipt first if it was entered in error.";
        }
        return null;
    }

    /** Why a receipt cannot be reversed, or null when it can. */
    public static String reversalProblem(String transactionType, boolean alreadyReversed, BigDecimal trustBalance,
                                         BigDecimal amount, String reason) {
        if (!"RECEIPT".equals(transactionType)) return "Only a debtor receipt can be reversed.";
        if (reason == null || reason.isBlank()) return "A reason is required to reverse a receipt.";
        if (alreadyReversed) return "This receipt has already been reversed.";
        if (trustBalance == null || amount == null || amount.compareTo(trustBalance) > 0) {
            return "This money has already been remitted to the client (only R" + trustBalance
                    + " is still held, receipt was R" + amount + "). It cannot be reversed here; "
                    + "recover it from the client and record the correction separately.";
        }
        return null;
    }

    /** One line of a trust reconciliation: what the ledger rows add up to against the balance the client record holds. */
    public record Reconciliation(BigDecimal receipts, BigDecimal reversals, BigDecimal remittances,
                                 BigDecimal expectedBalance, BigDecimal recordedBalance, BigDecimal difference,
                                 boolean balanced, BigDecimal refunds) {}

    public record Row(String type, BigDecimal amount) {}

    public static Reconciliation reconcile(List<Row> rows, BigDecimal recordedBalance) {
        BigDecimal receipts = BigDecimal.ZERO, reversals = BigDecimal.ZERO, remittances = BigDecimal.ZERO, refunds = BigDecimal.ZERO;
        for (Row r : rows) {
            switch (r.type()) {
                case "RECEIPT" -> receipts = receipts.add(r.amount());
                case "REVERSAL" -> reversals = reversals.add(r.amount());
                case "REMITTANCE" -> remittances = remittances.add(r.amount());
                case "REFUND" -> refunds = refunds.add(r.amount());
                default -> { }
            }
        }
        BigDecimal expected = receipts.subtract(reversals).subtract(remittances).subtract(refunds);
        BigDecimal recorded = recordedBalance == null ? BigDecimal.ZERO : recordedBalance;
        BigDecimal diff = recorded.subtract(expected);
        return new Reconciliation(receipts, reversals, remittances, expected, recorded, diff, diff.signum() == 0, refunds);
    }
}
