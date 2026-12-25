package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Money handed back to the patient, as the statement shows it (patch 1002). It is listed for information only: the statement's
 * "Total paid" and "Balance owing" are not changed by it (decided with the owner in 1001). The reason a refund was given is
 * internal and is never printed on a statement the patient receives.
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
}
