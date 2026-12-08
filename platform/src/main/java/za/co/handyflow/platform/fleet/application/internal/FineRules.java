package za.co.handyflow.platform.fleet.application.internal;

import za.co.handyflow.platform.fleet.domain.model.FineStage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The fine rules that need no database: who was driving, how long is left to act, what is owed today, and what a new fine needs.
 * Under AARTO a notice gives 32 days to pay at the discounted amount or to nominate the driver; a courtesy letter gives a further 32 days.
 * The extra fees on a courtesy letter or enforcement order are typed in from the letter, never assumed.
 */
public final class FineRules {

    private FineRules() {}

    /** Days to respond to an infringement notice or a courtesy letter. */
    public static final int RESPONSE_DAYS = 32;

    public record TripSpan(UUID driverId, String driverName, Instant start, Instant end) {}
    public record DriverMatch(UUID driverId, String driverName) {}

    public enum Urgency { NONE, OK, SOON, LAST_DAY, PASSED }

    /** The driver whose trip covered the moment of the offence. A trip with no end is still running. The latest start wins if trips overlap. */
    public static Optional<DriverMatch> identifyDriver(List<TripSpan> trips, Instant at) {
        return trips.stream()
                .filter(t -> t.driverId() != null && t.start() != null && !t.start().isAfter(at) && (t.end() == null || !t.end().isBefore(at)))
                .max(Comparator.comparing(TripSpan::start))
                .map(t -> new DriverMatch(t.driverId(), t.driverName()));
    }

    /** The last day to pay at the discount or nominate. Null at the enforcement order, which has no such window. */
    public static LocalDate dueBy(FineStage stage, LocalDate servedOn, LocalDate stageChangedOn) {
        return switch (stage) {
            case INFRINGEMENT_NOTICE -> servedOn.plusDays(RESPONSE_DAYS);
            case COURTESY_LETTER -> (stageChangedOn != null ? stageChangedOn : servedOn.plusDays(RESPONSE_DAYS)).plusDays(RESPONSE_DAYS);
            case ENFORCEMENT_ORDER -> null;
        };
    }

    public static long daysLeft(LocalDate dueBy, LocalDate today) {
        return ChronoUnit.DAYS.between(today, dueBy);
    }

    public static Urgency urgency(LocalDate dueBy, LocalDate today) {
        if (dueBy == null) return Urgency.NONE;
        long d = daysLeft(dueBy, today);
        if (d < 0) return Urgency.PASSED;
        if (d == 0) return Urgency.LAST_DAY;
        return d <= 7 ? Urgency.SOON : Urgency.OK;
    }

    /** What to pay today. The discount applies only at the infringement notice stage and only up to the last day. Fees are added on top. */
    public static BigDecimal amountDue(FineStage stage, BigDecimal penalty, BigDecimal discounted, LocalDate servedOn, LocalDate today, BigDecimal fees) {
        boolean discountOpen = stage == FineStage.INFRINGEMENT_NOTICE && discounted != null && !today.isAfter(dueBy(stage, servedOn, null));
        BigDecimal base = discountOpen ? discounted : penalty;
        return base.add(fees == null ? BigDecimal.ZERO : fees);
    }

    /** Days before the last day on which the daily sweep reminds the company. */
    public static boolean alertToday(long daysLeft) {
        return daysLeft == 14 || daysLeft == 7 || daysLeft == 3 || daysLeft == 1 || daysLeft == 0;
    }

    /** "2 days left", "last day today", "passed 5 days ago". */
    public static String when(long daysLeft) {
        if (daysLeft == 0) return "last day today";
        if (daysLeft == 1) return "1 day left";
        if (daysLeft > 0) return daysLeft + " days left";
        long over = -daysLeft;
        return "passed " + over + (over == 1 ? " day ago" : " days ago");
    }

    /** The first thing wrong with a new fine, in plain words, or null. */
    public static String problem(String noticeNumber, String offence, Instant offenceAt, Instant now, BigDecimal penalty, BigDecimal discounted, BigDecimal fees,
                                 LocalDate servedOn, LocalDate today) {
        if (noticeNumber == null || noticeNumber.isBlank()) return "Enter the notice number.";
        if (offence == null || offence.isBlank()) return "Enter what the offence was.";
        if (offenceAt == null) return "Enter when the offence happened.";
        if (offenceAt.isAfter(now.plus(5, ChronoUnit.MINUTES))) return "The offence cannot be in the future.";
        if (penalty == null || penalty.signum() <= 0) return "Enter the fine amount.";
        if (discounted != null && (discounted.signum() < 0 || discounted.compareTo(penalty) > 0)) return "The discounted amount cannot be more than the fine.";
        if (fees != null && fees.signum() < 0) return "Fees cannot be negative.";
        if (servedOn == null) return "Enter the date the notice was served on, or received by, the company.";
        if (servedOn.isAfter(today)) return "The notice cannot have been served in the future.";
        if (servedOn.isBefore(offenceAt.atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate())) return "The notice cannot be served before the offence.";
        return null;
    }
}
