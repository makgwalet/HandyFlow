package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Pure rules for spreading a premium paid in advance over the months it covers. */
public final class PrepaymentRules {
    private PrepaymentRules() {}

    /** A part to release to expense: the month the cost belongs to, the date to post it, and the amount. */
    public record Part(LocalDate month, LocalDate date, BigDecimal amount) {}

    /** Whole months the cover runs, to the nearest month. 365 days is 12, 91 days is 3, one month is 1. */
    public static int months(LocalDate coverFrom, LocalDate coverToExclusive) {
        if (coverFrom == null || coverToExclusive == null || !coverToExclusive.isAfter(coverFrom)) return 0;
        long days = ChronoUnit.DAYS.between(coverFrom, coverToExclusive);
        return (int) Math.round(days / 30.4375);
    }

    /** Only cover of two months or more is worth spreading. */
    public static boolean worthSpreading(int months, BigDecimal amount) { return months >= 2 && amount != null && amount.signum() > 0; }

    /** Equal parts to the cent; the last month takes whatever is left, so the parts always add up exactly. */
    public static List<BigDecimal> split(BigDecimal amount, int months) {
        List<BigDecimal> out = new ArrayList<>();
        BigDecimal each = amount.divide(BigDecimal.valueOf(months), 2, RoundingMode.DOWN);
        BigDecimal used = BigDecimal.ZERO;
        for (int i = 0; i < months - 1; i++) { out.add(each); used = used.add(each); }
        out.add(amount.subtract(used));
        return out;
    }

    /**
     * The parts, one per month starting with the month the cover starts. Each is dated the last day of its month, or the payment
     * date when that is later (a premium paid late catches up in one go, never before the money left the bank).
     */
    public static List<Part> parts(BigDecimal amount, LocalDate coverFrom, int months, LocalDate paidOn) {
        List<BigDecimal> amounts = split(amount, months);
        List<Part> out = new ArrayList<>();
        YearMonth m = YearMonth.from(coverFrom);
        for (int i = 0; i < months; i++) {
            LocalDate end = m.plusMonths(i).atEndOfMonth();
            out.add(new Part(m.plusMonths(i).atDay(1), paidOn != null && paidOn.isAfter(end) ? paidOn : end, amounts.get(i)));
        }
        return out;
    }

    /** Null when the choices are fine. */
    public static String configProblem(boolean spread, boolean postOn, UUID prepaidAccountId) {
        if (!spread) return null;
        if (!postOn) return "Spreading needs posting to Accounts to be switched on first";
        if (prepaidAccountId == null) return "Choose the prepaid account that holds premiums paid in advance";
        return null;
    }

    /** Null when "unpaid" may go ahead; a part already released to expense has to be reversed in Accounting first. */
    public static String unpayProblem(int releasedParts) {
        return releasedParts <= 0 ? null : releasedParts + " month" + (releasedParts == 1 ? " has" : "s have")
                + " already been moved to expense. Reverse those journals in Accounting first, then put the payment back as unpaid.";
    }
}
