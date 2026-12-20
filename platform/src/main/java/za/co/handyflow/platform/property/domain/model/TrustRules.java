package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Rules for owner mandates and the monthly trust reconciliation (PR-31). Pure. */
public final class TrustRules {
    private TrustRules() {}

    public record Item(String kind, BigDecimal amount) {}

    /** Deposits in transit and other additions raise the bank figure; unpresented payments and other deductions lower it. */
    public static BigDecimal itemsNet(List<Item> items) {
        BigDecimal n = BigDecimal.ZERO;
        for (Item i : items) {
            boolean plus = "DEPOSIT_IN_TRANSIT".equals(i.kind()) || "OTHER_ADD".equals(i.kind());
            n = plus ? n.add(i.amount()) : n.subtract(i.amount());
        }
        return n.setScale(2);
    }

    public static BigDecimal adjustedBank(BigDecimal bankBalance, BigDecimal itemsNet) { return bankBalance.add(itemsNet).setScale(2); }

    /** Positive: the trust account holds more than is owed. Negative: a shortfall, which is a serious breach. */
    public static BigDecimal difference(BigDecimal adjustedBank, BigDecimal ledgerTotal) { return adjustedBank.subtract(ledgerTotal).setScale(2); }

    /** The deposit difference (deposits on ended leases not yet settled) is shown for information. It does not decide whether the account balances. */
    public static boolean balanced(BigDecimal bankDifference) { return bankDifference.signum() == 0; }

    /** What stops sign-off. A difference can be signed off only with a written explanation. Null when it may go ahead. */
    public static String signOffProblem(BigDecimal bankDifference, String note) {
        if (balanced(bankDifference)) return null;
        if (note == null || note.trim().length() < 10) return "The figures do not agree. Write what explains the difference before signing off.";
        return null;
    }

    public static boolean shortfall(BigDecimal bankDifference) { return bankDifference.signum() < 0; }

    // ── Mandates ────────────────────────────────────────────────────────────

    /** ACTIVE (running), EXPIRING (ends within notice days), EXPIRED (past its end date but not ended), NOT_STARTED. */
    public static String mandateState(LocalDate start, LocalDate end, int noticeDays, LocalDate today) {
        if (start.isAfter(today)) return "NOT_STARTED";
        if (end == null) return "ACTIVE";
        if (end.isBefore(today)) return "EXPIRED";
        return ChronoUnit.DAYS.between(today, end) <= noticeDays ? "EXPIRING" : "ACTIVE";
    }

    /** Two live mandates for the same owner and property overlapping in time are not allowed. A mandate for all properties overlaps any. */
    public static boolean overlaps(LocalDate aStart, LocalDate aEnd, LocalDate bStart, LocalDate bEnd) {
        LocalDate aE = aEnd == null ? LocalDate.MAX : aEnd, bE = bEnd == null ? LocalDate.MAX : bEnd;
        return !aStart.isAfter(bE) && !bStart.isAfter(aE);
    }
}
