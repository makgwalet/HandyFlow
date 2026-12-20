package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Set;

/** POS-9b: layby rules. Pure. Money is rand to the cent. */
final class PosLaybyRules {
    private PosLaybyRules() {}

    static final Set<String> METHODS = Set.of("CASH", "CARD", "EFT");
    static final int MAX_LINES = 50;
    static final String NOT_ON = "Layby is not switched on for this business";

    static String settingsProblem(BigDecimal feePct, BigDecimal feeMin, Integer maxMonths, BigDecimal minDepositPct) {
        if (feePct == null || feePct.signum() < 0 || feePct.compareTo(new BigDecimal("50")) > 0) return "The cancellation fee must be between 0% and 50% of the layby total";
        if (feeMin == null || feeMin.signum() < 0) return "The minimum cancellation fee cannot be negative";
        if (maxMonths == null || maxMonths < 1 || maxMonths > 12) return "A layby can run for 1 to 12 months";
        if (minDepositPct == null || minDepositPct.signum() < 0 || minDepositPct.compareTo(new BigDecimal("100")) > 0) return "The minimum deposit must be between 0% and 100%";
        return null;
    }

    static String methodProblem(String method) {
        return method != null && METHODS.contains(method) ? null : "Pay a layby in cash, by card or by EFT";
    }

    /** The smallest deposit that starts a layby: the percentage of the total, rounded up to the cent, and never zero. */
    static BigDecimal minimumDeposit(BigDecimal total, BigDecimal minPct) {
        BigDecimal m = total.multiply(minPct).divide(new BigDecimal("100"), 2, RoundingMode.UP);
        return m.signum() <= 0 ? new BigDecimal("0.01") : m;
    }

    static String depositProblem(BigDecimal deposit, BigDecimal total, BigDecimal minPct) {
        if (total == null || total.signum() <= 0) return "There is nothing to put on layby";
        if (deposit == null || deposit.signum() <= 0) return "Take a deposit to start a layby";
        if (deposit.scale() > 2) return "The amount can have at most two decimals";
        if (deposit.compareTo(total) > 0) return "The deposit is more than the layby total. Make an ordinary sale instead";
        BigDecimal min = minimumDeposit(total, minPct);
        if (deposit.compareTo(min) < 0) return "The deposit must be at least R" + min.toPlainString();
        return null;
    }

    static String paymentProblem(BigDecimal amount, BigDecimal balance) {
        if (amount == null || amount.signum() <= 0) return "The amount must be more than zero";
        if (amount.scale() > 2) return "The amount can have at most two decimals";
        if (amount.compareTo(balance) > 0) return "That is more than the R" + balance.toPlainString() + " still owing";
        return null;
    }

    static String termProblem(Integer months, int maxMonths) {
        if (months == null) return null;
        if (months < 1 || months > maxMonths) return "A layby can run for 1 to " + maxMonths + " months";
        return null;
    }

    static LocalDate dueDate(LocalDate start, Integer months, int maxMonths) {
        return start.plusMonths(months == null ? maxMonths : months);
    }

    /** What the shop keeps when a layby is cancelled: the percentage of the total, at least the minimum, never more than was paid. */
    static BigDecimal cancelFee(BigDecimal total, BigDecimal paid, BigDecimal pct, BigDecimal min) {
        BigDecimal fee = total.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP).max(min);
        return fee.min(paid).max(BigDecimal.ZERO);
    }

    static boolean paidInFull(BigDecimal total, BigDecimal paid) { return paid.compareTo(total) >= 0; }

    static boolean overdue(String status, LocalDate due, LocalDate today) { return "ACTIVE".equals(status) && due != null && due.isBefore(today); }

    static String number(long seq) { return String.format("LB%05d", seq); }

    /** A reason or note: trimmed, null when empty, at most {@code max} characters (else null and the caller refuses). */
    static String text(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t.length() > max ? null : t;
    }
}
