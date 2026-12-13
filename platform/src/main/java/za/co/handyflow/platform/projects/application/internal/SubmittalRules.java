package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/** Tracking rules for submittals and drawings, free of Spring so they are tested alone. */
public final class SubmittalRules {

    private SubmittalRules() {}

    public static final Set<String> BALL = Set.of("CONTRACTOR", "DESIGNER", "CLIENT", "INTERNAL");

    /** A document that has been decided or retired is no longer waiting on anyone. */
    private static final Set<String> CLOSED = Set.of("APPROVED", "REJECTED", "SUPERSEDED", "VOIDED");

    public static boolean open(String status) { return status != null && !CLOSED.contains(status); }

    /** Days past the date it was needed by, 0 when not late, never negative. */
    public static long daysOverdue(String status, LocalDate due, LocalDate today) {
        if (due == null || !open(status) || !today.isAfter(due)) return 0;
        return ChronoUnit.DAYS.between(due, today);
    }

    /** Null when the "waiting on" value is usable (empty is allowed). */
    public static String ballProblem(String ball) {
        if (ball == null || ball.isBlank()) return null;
        return BALL.contains(ball) ? null : "Waiting on must be one of: contractor, designer, client, internal";
    }

    public static String clean(String ball) { return ball == null || ball.isBlank() ? null : ball.trim(); }
}
