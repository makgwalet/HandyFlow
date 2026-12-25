package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Money handed back to the patient, as the statement shows it (patch 1002). Since patch 1005 the money handed back that counts
 * against what was paid is taken off in its own line, "Less money handed back", and the balance follows. Refunds made before 1005
 * are listed only. The reason a refund was given is internal and is never printed on a statement the patient receives.
 */
final class StatementRefundRules {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private StatementRefundRules() {}

    record Line(LocalDate date, BigDecimal amount) {}

    /** The refunds made in the statement's period (either end may be open), oldest first, as a date and an amount only. */
    static List<Line> inPeriod(List<ClinicPatientRefundService.Refund> refunds, LocalDate from, LocalDate to) {
        if (refunds == null) return List.of();
        return refunds.stream()
                .filter(r -> r.refundedAt() != null) // a refund always has its time; one without cannot be placed in a period
                .map(r -> new Line(r.refundedAt().atZone(SAST).toLocalDate(), r.amount()))
                .filter(l -> (from == null || !l.date().isBefore(from)) && (to == null || !l.date().isAfter(to)))
                .sorted(java.util.Comparator.comparing(Line::date))
                .toList();
    }

    static BigDecimal total(List<Line> lines) {
        return lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What the refunds that count against payments add up to in the statement's period (either end may be open), by South African date. */
    static BigDecimal countedInPeriod(List<ClinicPatientRefundService.Counted> counted, LocalDate from, LocalDate to) {
        if (counted == null) return BigDecimal.ZERO;
        return counted.stream()
                .filter(c -> c.refundedAt() != null)
                .filter(c -> { LocalDate d = c.refundedAt().atZone(SAST).toLocalDate(); return (from == null || !d.isBefore(from)) && (to == null || !d.isAfter(to)); })
                .map(ClinicPatientRefundService.Counted::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What the patient still owes: their portion less what they paid, plus what was handed back out of it; never below nothing. */
    static BigDecimal balance(BigDecimal patientPortion, BigDecimal paid, BigDecimal handedBack) {
        BigDecimal p = patientPortion == null ? BigDecimal.ZERO : patientPortion;
        BigDecimal a = paid == null ? BigDecimal.ZERO : paid;
        BigDecimal h = handedBack == null ? BigDecimal.ZERO : handedBack;
        return p.subtract(a.subtract(h)).max(BigDecimal.ZERO);
    }

    /** The sentence under the Handed back list, which says how much of it is taken off the totals. */
    static String note(BigDecimal listed, BigDecimal counted) {
        String total = "Total handed back: R " + String.format(java.util.Locale.US, "%,.2f", listed) + ". ";
        if (counted == null || counted.signum() == 0) return total + "Shown for information; it is not included in the totals above.";
        if (counted.compareTo(listed) == 0) return total + "It has been taken off the amount shown as paid.";
        return total + "R " + String.format(java.util.Locale.US, "%,.2f", counted) + " of it has been taken off the amount shown as paid; the rest was handed back earlier and is shown for information.";
    }
}
