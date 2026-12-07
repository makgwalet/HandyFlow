package za.co.handyflow.platform.fuel.application.internal;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/**
 * What the book said the tank held at the moment a dip was taken, not when the server got it.
 * A dip taken offline at 06:00 and replayed at 09:00 must be compared with the 06:00 book, or the dispatches made at 07:00 show up as a false loss.
 * Book at the time = level now minus the stock movements posted since.
 */
public final class FuelBookAt {
    /** A reading this close to now is compared with the current level (movements are stamped to the same moment). */
    static final Duration NEAR_NOW = Duration.ofMinutes(2);

    private FuelBookAt() {}

    /**
     * @param movementsAfter net litres posted to the tank after {@code readAt} (negative when more left than arrived); null when not looked up
     * @return the book level at {@code readAt}, or the current level when it cannot be worked out sensibly (no time, a future time, or a result
     *         below zero or above capacity, which means the ledger does not fully explain the level)
     */
    public static BigDecimal at(BigDecimal currentLevel, BigDecimal capacity, Instant readAt, Instant now, BigDecimal movementsAfter) {
        if (readAt == null || movementsAfter == null || !readAt.isBefore(now.minus(NEAR_NOW))) return currentLevel;
        BigDecimal then = currentLevel.subtract(movementsAfter);
        if (then.signum() < 0 || (capacity != null && then.compareTo(capacity) > 0)) return currentLevel;
        return then;
    }

    /** Whether the movements after the reading are worth looking up at all. */
    public static boolean needsLookup(Instant readAt, Instant now) {
        return readAt != null && readAt.isBefore(now.minus(NEAR_NOW));
    }
}
