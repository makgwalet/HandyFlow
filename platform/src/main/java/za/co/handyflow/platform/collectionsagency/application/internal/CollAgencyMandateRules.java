package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Pure rules for a creditor client's mandate: whether it is in force, and what it allows. */
public final class CollAgencyMandateRules {

    private CollAgencyMandateRules() {}

    public record Mandate(LocalDate startDate, LocalDate endDate, String scopeNote, BigDecimal minSettlementPct,
                          Integer maxPlanMonths, boolean enforced, String documentReference) {}

    /** Why the mandate cannot be saved, or null. */
    public static String mandateProblem(Mandate m) {
        if (m.startDate() == null) return "Enter the date the mandate starts.";
        if (m.endDate() != null && m.endDate().isBefore(m.startDate())) return "The end date cannot be before the start date.";
        if (m.minSettlementPct() != null && (m.minSettlementPct().signum() <= 0 || m.minSettlementPct().compareTo(new BigDecimal("100")) > 0)) {
            return "The minimum settlement must be more than 0 and at most 100 percent.";
        }
        if (m.maxPlanMonths() != null && m.maxPlanMonths() < 1) return "The longest payment plan must be at least 1 month.";
        if (m.enforced() && (m.documentReference() == null || m.documentReference().isBlank())) {
            return "Give the reference of the signed mandate before enforcing it.";
        }
        return null;
    }

    /** NOT_STARTED, ACTIVE, EXPIRING_SOON (within 30 days) or EXPIRED. */
    public static String status(Mandate m, LocalDate today) {
        if (today.isBefore(m.startDate())) return "NOT_STARTED";
        if (m.endDate() == null) return "ACTIVE";
        if (today.isAfter(m.endDate())) return "EXPIRED";
        return ChronoUnit.DAYS.between(today, m.endDate()) <= 30 ? "EXPIRING_SOON" : "ACTIVE";
    }

    /** Why debts cannot be placed on this date, or null. Only judged when the mandate is enforced. */
    public static String placementProblem(Mandate m, LocalDate placedDate) {
        if (m == null || !m.enforced()) return null;
        if (placedDate.isBefore(m.startDate())) return "The mandate for this client starts on " + m.startDate() + ".";
        if (m.endDate() != null && placedDate.isAfter(m.endDate())) return "The mandate for this client ended on " + m.endDate() + ".";
        return null;
    }

    /** Why a payment plan is outside the mandate, or null. Only judged when the mandate is enforced. */
    public static String planProblem(Mandate m, BigDecimal totalAgreed, BigDecimal currentBalance, String frequency,
                                     int installments, LocalDate planStart, LocalDate today) {
        if (m == null || !m.enforced()) return null;
        if (m.endDate() != null && today.isAfter(m.endDate())) return "The mandate for this client ended on " + m.endDate() + ".";
        if (m.minSettlementPct() != null && currentBalance != null && currentBalance.signum() > 0) {
            BigDecimal floor = currentBalance.multiply(m.minSettlementPct()).divide(new BigDecimal("100"), 2, RoundingMode.CEILING);
            if (totalAgreed.compareTo(floor) < 0) {
                return "The plan collects R" + totalAgreed + ", which is less than the R" + floor + " the mandate requires ("
                        + m.minSettlementPct().stripTrailingZeros().toPlainString() + "% of the balance). Get the client's written approval and change the mandate first.";
            }
        }
        if (m.maxPlanMonths() != null && planStart != null && frequency != null) {
            LocalDate end = switch (frequency) {
                case "WEEKLY" -> planStart.plusDays(7L * installments);
                case "FORTNIGHTLY" -> planStart.plusDays(14L * installments);
                default -> planStart.plusMonths(installments);
            };
            if (end.isAfter(planStart.plusMonths(m.maxPlanMonths()))) {
                return "The plan runs to " + end + ", longer than the " + m.maxPlanMonths() + " months the mandate allows.";
            }
        }
        return null;
    }
}
