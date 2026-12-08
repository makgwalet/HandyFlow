package za.co.handyflow.platform.fleet.domain.model;

import java.util.Collection;

/**
 * When a tracker's odometer may move the vehicle's odometer (audit E7). Pure.
 * <p>
 * The vehicle's odometer only goes up. A tracker reading is used only when it is higher than the vehicle's, and not by more than
 * the tenant's jump limit in one go: a tracker fitted new (counting from zero), swapped between vehicles, or a garbled value
 * would otherwise wreck service-due, fuel analytics and the logbook. Such a reading is ignored and shown on the set-up screen
 * for the office to look at. The tracker's value is rounded down so the vehicle never reads ahead of the tracker.
 */
public final class TelematicsOdometerRules {
    private TelematicsOdometerRules() {}

    public static final int DEFAULT_MAX_JUMP_KM = 2_000, MIN_MAX_JUMP_KM = 50, MAX_MAX_JUMP_KM = 20_000;
    /** A tracker this far under the vehicle is reported as behind (a fresh device, or one moved from another vehicle). */
    public static final int BEHIND_REPORT_KM = 100;

    public enum Outcome { ACCEPT, NO_READING, NOT_HIGHER, TOO_FAR, BEHIND }

    public record Decision(Outcome outcome, int odometer) {
        public boolean accepted() { return outcome == Outcome.ACCEPT; }
    }

    public static Decision decide(int current, Double reportedKm, int maxJumpKm) {
        if (reportedKm == null || reportedKm.isNaN() || reportedKm.isInfinite() || reportedKm <= 0 || reportedKm > Integer.MAX_VALUE)
            return new Decision(Outcome.NO_READING, current);
        int reported = (int) Math.floor(reportedKm);
        if (reported == current) return new Decision(Outcome.NOT_HIGHER, current);
        if (reported < current) return new Decision(current - reported > BEHIND_REPORT_KM ? Outcome.BEHIND : Outcome.NOT_HIGHER, current);
        if ((long) reported - current > maxJumpKm) return new Decision(Outcome.TOO_FAR, current);
        return new Decision(Outcome.ACCEPT, reported);
    }

    /** The highest usable reading in a batch, or null. A device odometer only counts up, so the highest is the latest. */
    public static Double best(Collection<Double> readings) {
        Double best = null;
        for (Double r : readings) {
            if (r == null || r.isNaN() || r.isInfinite() || r <= 0) continue;
            if (best == null || r > best) best = r;
        }
        return best;
    }

    /** Why this jump limit can't be saved, or null. */
    public static String limitProblem(int maxJumpKm) {
        if (maxJumpKm < MIN_MAX_JUMP_KM || maxJumpKm > MAX_MAX_JUMP_KM)
            return "The jump limit must be between " + MIN_MAX_JUMP_KM + " and " + MAX_MAX_JUMP_KM + " km.";
        return null;
    }

    /** One line for the set-up screen explaining a reading that was not used, or null when nothing needs saying. */
    public static String explain(Decision d, int current, Double reportedKm) {
        if (reportedKm == null) return null;
        return switch (d.outcome()) {
            case TOO_FAR -> "The tracker reads " + (int) Math.floor(reportedKm) + " km, which is more than the jump limit above the vehicle's " + current
                    + " km. Check the tracker, or correct the vehicle's odometer.";
            case BEHIND -> "The tracker reads " + (int) Math.floor(reportedKm) + " km, well under the vehicle's " + current
                    + " km. It may be a new device or one moved from another vehicle. The vehicle's odometer is not lowered.";
            default -> null;
        };
    }
}
