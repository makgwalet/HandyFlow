package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;

/** The state rules of a subcontractor's claim, free of Spring. The money maths is {@link ClaimRules}. */
public final class SubcontractClaimRules {

    private SubcontractClaimRules() {}

    /** Null when a new claim may be started on an order: it must be issued and have no claim still open (draft or certified, not yet billed). */
    public static String newClaimProblem(String orderStatus, boolean hasOpenClaim) {
        if (!"ISSUED".equals(orderStatus)) return "Claims can only be recorded on an issued order";
        if (hasOpenClaim) return "The last claim on this order is not billed yet: bill or cancel it first";
        return null;
    }

    /** Null when the claim can be certified. A blocked supplier needs a reason, as when the order was issued. */
    public static String certifyProblem(String status, ClaimRules.Totals totals, boolean blocked, String overrideReason) {
        if (!"DRAFT".equals(status)) return "Only a draft claim can be certified";
        if (totals.gross().signum() <= 0) return "Nothing is certified yet: enter the certified amount on at least one line";
        if (totals.due().signum() < 0) return "The certified amount is below what was certified before";
        if (blocked && (overrideReason == null || overrideReason.isBlank()))
            return "The supplier's documents are missing or expired: give a reason to certify anyway";
        return null;
    }

    /** What is paid: the amount due less contra-charges. */
    public static BigDecimal payable(BigDecimal due, BigDecimal contra) {
        return ClaimRules.money(ClaimRules.money(due).subtract(ClaimRules.money(contra)));
    }

    /** Null when a bill can be made: a certified claim with something left to pay and a usable VAT amount. */
    public static String billProblem(String status, BigDecimal payable, BigDecimal vat) {
        if (!"CERTIFIED".equals(status)) return "Only a certified claim can be billed";
        if (payable == null || payable.signum() <= 0) return "There is nothing to pay on this claim after contra-charges";
        if (vat != null && (vat.signum() < 0 || vat.compareTo(payable) > 0)) return "The VAT amount must be between 0 and the amount to pay";
        return null;
    }

    /** Null when the contra-charges fit: each has a description and an amount above zero, and together they leave nothing negative to pay. */
    public static String contraProblem(java.util.List<String> descriptions, java.util.List<BigDecimal> amounts, BigDecimal due) {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < amounts.size(); i++) {
            if (descriptions.get(i) == null || descriptions.get(i).isBlank()) return "Every contra-charge needs a description";
            if (amounts.get(i) == null || amounts.get(i).signum() <= 0) return "A contra-charge must be more than zero";
            total = total.add(ClaimRules.money(amounts.get(i)));
        }
        if (total.compareTo(ClaimRules.money(due)) > 0) return "Contra-charges of R " + total.toPlainString() + " are more than the R " + ClaimRules.money(due).toPlainString() + " due";
        return null;
    }

    /** Null when {@code amount} of retention may be released now. */
    public static String releaseProblem(String orderStatus, BigDecimal amount, BigDecimal available, BigDecimal vat, String reason) {
        if (!"ISSUED".equals(orderStatus) && !"COMPLETE".equals(orderStatus)) return "Retention can only be released on an issued or complete order";
        if (amount == null || amount.signum() <= 0) return "Enter the amount to release";
        if (ClaimRules.money(amount).compareTo(ClaimRules.money(available)) > 0) return "Only R " + ClaimRules.money(available).toPlainString() + " of retention is available to release";
        if (vat != null && (vat.signum() < 0 || vat.compareTo(ClaimRules.money(amount)) > 0)) return "The VAT amount must be between 0 and the amount released";
        if (reason == null || reason.isBlank()) return "Say why the retention is released";
        return null;
    }

    public static String cancelProblem(String status) {
        if ("DRAFT".equals(status) || "CERTIFIED".equals(status)) return null;
        return "BILLED".equals(status) ? "A billed claim cannot be cancelled: cancel the bill in AP" : "This claim is already cancelled";
    }

    /** Null when the claimed amount may be recorded: not below zero and not above what the subcontractor can claim on the line. */
    public static String claimedProblem(int lineNumber, BigDecimal claimed, BigDecimal lineAmount) {
        if (claimed == null || claimed.signum() < 0) return "Line " + lineNumber + ": the amount cannot be below zero";
        if (ClaimRules.money(claimed).compareTo(ClaimRules.money(lineAmount)) > 0)
            return "Line " + lineNumber + ": more than the order amount of R " + ClaimRules.money(lineAmount).toPlainString();
        return null;
    }
}
