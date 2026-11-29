package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.invoicing.domain.model.VatRules;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * VAT is due at the rate in force when the supply is made, which for an invoice is the day it is issued. A recurring schedule or
 * an accepted quote stores a rate when it is set up, so its lines are re-rated when the invoice is issued: the price excluding
 * VAT stays and the VAT is worked out again. Only standard-rated lines move; a zero-rated or exempt line stays at 0, and a company
 * that is not registered on the issue day charges 0. A line's category is not stored, so a positive rate that equals the standard
 * rate in force when the line was set is read as STANDARD; any other positive rate is a manual rate and is left alone.
 * Pure.
 */
public final class VatRerateRules {
    private VatRerateRules() {}

    private static BigDecimal two(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /**
     * The rate to put on the issued line.
     *
     * @param stored           the rate stored on the schedule or quote line
     * @param registered       whether the company is VAT registered on the issue day
     * @param standardAtIssue  the standard rate on the issue day
     * @param standardWhenSet  the standard rate on the day the line was set (null when unknown: then a positive rate is read as standard)
     */
    public static BigDecimal rateAtIssue(BigDecimal stored, boolean registered, BigDecimal standardAtIssue, BigDecimal standardWhenSet) {
        if (!registered) return two(BigDecimal.ZERO);
        if (stored == null || stored.signum() == 0) return two(BigDecimal.ZERO);
        if (isManual(stored, standardWhenSet)) return two(stored);
        return two(standardAtIssue);
    }

    /** A positive rate that was not the standard rate when the line was set: kept as it is. */
    public static boolean isManual(BigDecimal stored, BigDecimal standardWhenSet) {
        return stored != null && stored.signum() > 0 && standardWhenSet != null && two(stored).compareTo(two(standardWhenSet)) != 0;
    }

    /**
     * Whether the standard rate or the company's registration changed between the start of the period supplied and the issue day.
     * Such a supply falls under the VAT Act's rules for supplies that span a rate change (s67A), so it is flagged for a person to
     * review and nothing is split automatically.
     */
    public static boolean spansRateChange(VatRules.Treatment atPeriodStart, VatRules.Treatment atIssue) {
        if (atPeriodStart == null || atIssue == null) return false;
        return atPeriodStart.registered() != atIssue.registered() || two(atPeriodStart.ratePercent()).compareTo(two(atIssue.ratePercent())) != 0;
    }

    /** What to tell the person who reviews a supply that spans a rate change. */
    public static String reviewNote(String documentNumber, java.time.LocalDate periodStart, java.time.LocalDate issueDate, BigDecimal rateThen, BigDecimal rateNow) {
        return "Invoice " + documentNumber + " covers a period starting " + periodStart + ", when VAT was " + two(rateThen).toPlainString()
                + "%, and was issued on " + issueDate + ", when it is " + two(rateNow).toPlainString()
                + "%. It was issued at the rate in force on the issue date. Supplies that span a rate change have special rules (VAT Act s67A): please check it.";
    }
}
