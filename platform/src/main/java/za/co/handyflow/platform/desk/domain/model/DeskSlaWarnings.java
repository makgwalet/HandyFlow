package za.co.handyflow.platform.desk.domain.model;

import java.time.Duration;
import java.time.Instant;

/** How far through its SLA window a ticket is. Pure. */
public final class DeskSlaWarnings {

    private DeskSlaWarnings() {}

    /**
     * Percentage of the time between creation and the deadline that has passed (0 or less before creation,
     * above 100 once past the deadline). Measured on the clock face, so for working-hours tickets it is an estimate.
     * Returns -1 when there is no usable window.
     */
    public static int elapsedPercent(Instant created, Instant due, Instant now) {
        if (created == null || due == null || !due.isAfter(created)) return -1;
        double total = Duration.between(created, due).toMillis();
        double done = Duration.between(created, now).toMillis();
        return (int) Math.floor(done * 100.0 / total);
    }

    /** True when the ticket has reached the rule's percentage and is not yet past the deadline. */
    public static boolean warningDue(int elapsedPercent, int rulePercent) {
        return elapsedPercent >= 0 && elapsedPercent >= rulePercent && elapsedPercent < 100;
    }
}
