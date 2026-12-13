package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Wording of the client-link reminder. Pure, so it can be tested without Spring. */
public final class PortalLinkRules {
    private PortalLinkRules() {}

    /** How far ahead a link is mentioned, and how long after it ran out. */
    public static final int DAYS_AHEAD = 14;
    public static final int DAYS_BEHIND = 14;

    /** Whole days from today to the day the link ends: negative once it has ended. */
    public static long daysLeft(LocalDate expiresOn, LocalDate today) { return ChronoUnit.DAYS.between(today, expiresOn); }

    public static String line(String project, LocalDate expiresOn, LocalDate today) {
        long d = daysLeft(expiresOn, today);
        if (d < 0) return project + ": the client link ran out " + expiresOn + " (" + (-d) + (d == -1 ? " day ago" : " days ago") + ")";
        if (d == 0) return project + ": the client link runs out today";
        return project + ": the client link runs out " + expiresOn + " (" + d + (d == 1 ? " day left)" : " days left)");
    }
}
