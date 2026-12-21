package za.co.handyflow.platform.complianceservices.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** When an agreement renews itself, for how long, and what the new fee is. Pure date and money arithmetic. */
public final class RenewalRules {

    private RenewalRules() {}

    public static final int MAX_CATCH_UP = 24;                 // never loop more than this many terms in one run
    public static final BigDecimal MAX_ESCALATION = new BigDecimal("100");

    /** The term ended (today is on or after the end date) and the agreement is active and set to renew. */
    public static boolean due(String status, boolean autoRenew, LocalDate end, LocalDate today) {
        return AgreementRules.ACTIVE.equals(status) && autoRenew && end != null && today != null && !today.isBefore(end);
    }

    /** Whole months in the term, counted from the start to the day after the end. A term that is not a whole number of months, or shorter than a month, counts as 12. */
    public static int termMonths(LocalDate start, LocalDate end) {
        if (start == null || end == null) return 12;
        long m = ChronoUnit.MONTHS.between(start, end.plusDays(1));
        if (m < 1 || !start.plusMonths(m).equals(end.plusDays(1))) return 12;
        return (int) Math.min(m, 120);
    }

    /** The last day of the term that starts the day after {@code end}. */
    public static LocalDate nextEnd(LocalDate end, int months) {
        return end.plusDays(1).plusMonths(months).minusDays(1);
    }

    /** The fee after the yearly increase, to the cent. A blank or zero percentage leaves it unchanged. */
    public static BigDecimal escalate(BigDecimal amount, BigDecimal percent) {
        if (percent == null || percent.signum() == 0) return amount;
        return amount.multiply(BigDecimal.ONE.add(percent.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP))).setScale(2, RoundingMode.HALF_UP);
    }

    public static String escalationProblem(BigDecimal percent) {
        if (percent == null) return null;
        if (percent.signum() < 0) return "The yearly increase cannot be less than zero";
        if (percent.compareTo(MAX_ESCALATION) > 0) return "The yearly increase cannot be more than 100%";
        return null;
    }
}
