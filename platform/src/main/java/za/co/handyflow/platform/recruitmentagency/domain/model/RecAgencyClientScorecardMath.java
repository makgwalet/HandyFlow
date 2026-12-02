package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Works out how the agency has served one client and how the client has treated the agency. Pure rules over plain facts, so every figure
 * can be tested without a database. Percentages are whole numbers; averages are whole days; a figure with nothing behind it is null
 * rather than zero, so the screen shows "-" instead of a false 0%.
 */
public final class RecAgencyClientScorecardMath {

    private RecAgencyClientScorecardMath() {}

    /** A client counts as new until it has been on the books this long, or has had its first placement. */
    public static final int NEW_CLIENT_DAYS = 90;
    /** Too few placements to judge a fall-out rate fairly. */
    public static final int MIN_PLACEMENTS_FOR_FALLOUT = 4;
    public static final int MIN_SUBMISSIONS_FOR_FIT = 5;
    public static final int QUIET_DAYS = 60;

    public record RoleFact(String status, LocalDate openedOn, LocalDate firstPlacedOn) {}

    /** What happened to one submitted candidate. rejectionReason is only set when the client turned them down. */
    public record SubmissionFact(boolean reachedInterview, boolean reachedOffer, boolean placed,
                                 boolean failedGuarantee, boolean rejectedByClient, String rejectionReason) {}

    public record InvoiceFact(BigDecimal total, BigDecimal credited, BigDecimal paid, LocalDate invoiceDate,
                              LocalDate dueDate, LocalDate paidOn, String status) {}

    public record Signal(String level, String text) {} // level: GOOD | WATCH | RISK | INFO

    public record Reason(String reason, long count) {}

    public record Scorecard(
            int rolesTotal, int rolesOpen, int rolesFilled, Integer fillRatePct, Integer avgDaysToFill,
            int submissions, int interviews, int offers, int placements,
            Integer interviewRatePct, Integer placementRatePct,
            int guaranteeFailures, Integer guaranteeFailurePct,
            BigDecimal billed, BigDecimal collected, BigDecimal outstanding, Integer avgDaysToPay, int overdueInvoices,
            LocalDate clientSince, boolean isNew, Integer daysSinceContact, int followUpsDue,
            List<Reason> topRejectionReasons, List<Signal> signals) {}

    public static Scorecard compute(LocalDate today, LocalDate clientSince, List<RoleFact> roles,
                                    List<SubmissionFact> submissions, List<InvoiceFact> invoices,
                                    LocalDate lastContactOn, int followUpsDue) {
        int rolesOpen = 0, rolesFilled = 0, rolesCounted = 0;
        List<Long> fillDays = new ArrayList<>();
        for (RoleFact r : roles) {
            if ("CANCELLED".equals(r.status())) continue;
            rolesCounted++;
            if ("FILLED".equals(r.status())) rolesFilled++;
            else rolesOpen++;
            if (r.openedOn() != null && r.firstPlacedOn() != null && !r.firstPlacedOn().isBefore(r.openedOn())) {
                fillDays.add(ChronoUnit.DAYS.between(r.openedOn(), r.firstPlacedOn()));
            }
        }
        Integer fillRate = rolesCounted == 0 ? null : pct(rolesFilled, rolesCounted);
        Integer avgFill = average(fillDays);

        int subs = submissions.size(), interviews = 0, offers = 0, placed = 0, failed = 0;
        Map<String, Long> reasons = new HashMap<>();
        for (SubmissionFact s : submissions) {
            if (s.reachedInterview()) interviews++;
            if (s.reachedOffer()) offers++;
            if (s.placed()) placed++;
            if (s.failedGuarantee()) failed++;
            if (s.rejectedByClient()) {
                String why = s.rejectionReason() == null || s.rejectionReason().isBlank() ? "No reason recorded" : s.rejectionReason().trim();
                reasons.merge(why, 1L, Long::sum);
            }
        }
        Integer interviewRate = subs == 0 ? null : pct(interviews, subs);
        Integer placementRate = subs == 0 ? null : pct(placed, subs);
        Integer failRate = placed == 0 ? null : pct(failed, placed);
        List<Reason> topReasons = reasons.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.<String, Long>comparingByKey()))
                .limit(3).map(e -> new Reason(e.getKey(), e.getValue())).toList();

        BigDecimal billed = BigDecimal.ZERO, collected = BigDecimal.ZERO, outstanding = BigDecimal.ZERO;
        List<Long> payDays = new ArrayList<>();
        int overdue = 0;
        for (InvoiceFact i : invoices) {
            if ("DRAFT".equals(i.status())) continue;
            BigDecimal net = i.total().subtract(nz(i.credited()));
            billed = billed.add(net);
            collected = collected.add(nz(i.paid()));
            BigDecimal balance = net.subtract(nz(i.paid()));
            if (balance.signum() > 0) {
                outstanding = outstanding.add(balance);
                if (i.dueDate() != null && today.isAfter(i.dueDate())) overdue++;
            }
            if (i.paidOn() != null && i.invoiceDate() != null && "PAID".equals(i.status())) {
                payDays.add(ChronoUnit.DAYS.between(i.invoiceDate(), i.paidOn()));
            }
        }
        Integer avgPay = average(payDays);

        boolean isNew = clientSince == null
                || (placed == 0 && ChronoUnit.DAYS.between(clientSince, today) <= NEW_CLIENT_DAYS)
                || (placed == 0 && rolesCounted <= 1);
        Integer sinceContact = lastContactOn == null ? null : (int) ChronoUnit.DAYS.between(lastContactOn, today);

        List<Signal> signals = new ArrayList<>();
        if (isNew) signals.add(new Signal("INFO", "New client: no placement yet, so there is not much history to judge."));
        if (failRate != null && placed >= MIN_PLACEMENTS_FOR_FALLOUT) {
            if (failRate >= 25) signals.add(new Signal("RISK", failRate + "% of placements failed their guarantee. Check the briefs and the role fit before the next search."));
            else if (failed == 0) signals.add(new Signal("GOOD", "No placement has failed its guarantee."));
        }
        if (interviewRate != null && subs >= MIN_SUBMISSIONS_FOR_FIT) {
            if (interviewRate < 30) signals.add(new Signal("WATCH", "Only " + interviewRate + "% of submitted candidates reach interview. The shortlist may not match what they want."));
            else if (interviewRate >= 60) signals.add(new Signal("GOOD", interviewRate + "% of submitted candidates reach interview: shortlists are landing well."));
        }
        if (avgPay != null && avgPay > 45) signals.add(new Signal("WATCH", "Pays on average " + avgPay + " days after the invoice."));
        if (overdue > 0) signals.add(new Signal("RISK", overdue + (overdue == 1 ? " invoice is" : " invoices are") + " overdue."));
        if (rolesOpen > 0 && sinceContact != null && sinceContact > QUIET_DAYS) {
            signals.add(new Signal("WATCH", "Open roles, but no contact for " + sinceContact + " days."));
        }
        if (rolesOpen > 0 && sinceContact == null) signals.add(new Signal("WATCH", "Open roles, but no contact has been logged yet."));
        if (followUpsDue > 0) signals.add(new Signal("WATCH", followUpsDue + (followUpsDue == 1 ? " follow-up is" : " follow-ups are") + " due."));

        return new Scorecard(rolesCounted, rolesOpen, rolesFilled, fillRate, avgFill, subs, interviews, offers, placed,
                interviewRate, placementRate, failed, failRate, billed, collected, outstanding, avgPay, overdue,
                clientSince, isNew, sinceContact, followUpsDue, topReasons, signals);
    }

    static int pct(long part, long whole) {
        return (int) Math.round(part * 100.0 / whole);
    }

    static Integer average(List<Long> days) {
        if (days.isEmpty()) return null;
        long sum = 0;
        for (long d : days) sum += d;
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(days.size()), 0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
