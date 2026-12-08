package za.co.handyflow.platform.earthmoving.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Meter type and unit, and the rules for correcting a reading or changing the meter. */
public final class MeterRules {
    private MeterRules() {}

    public static final String HOURS = "HOURS";
    public static final String KILOMETRES = "KILOMETRES";
    public static final List<String> TYPES = List.of(HOURS, KILOMETRES);
    public static final List<String> SOURCES = List.of("MANUAL", "SHIFT", "SERVICE", "CORRECTION", "TYPE_CHANGE", "FIELD");

    /** Blank means hours (the default for every machine that existed before meter types). */
    public static String normalizeType(String type) {
        if (type == null || type.isBlank()) return HOURS;
        String t = type.trim().toUpperCase();
        if (!TYPES.contains(t)) throw new IllegalArgumentException("Meter type must be one of " + TYPES + ".");
        return t;
    }

    public static String unit(String type) { return KILOMETRES.equals(type) ? "km" : "hrs"; }
    public static String word(String type) { return KILOMETRES.equals(type) ? "kilometres" : "hours"; }

    /**
     * A correction fixes a reading that was entered wrongly. It is the only way a reading goes down, so it needs a reason,
     * must differ from the current reading, may not drop below the reading before the one it corrects (floor), and may
     * not leave the last service ahead of the meter.
     */
    public static String checkCorrection(BigDecimal current, BigDecimal corrected, BigDecimal floor, BigDecimal lastService, String reason) {
        if (corrected == null || corrected.signum() < 0) throw new IllegalArgumentException("Give the corrected reading (zero or more).");
        if (current != null && corrected.compareTo(current) == 0) throw new IllegalArgumentException("That is already the current reading.");
        String why = EarthmovingRules.requireReason(reason, "correcting a meter reading");
        if (floor != null && corrected.compareTo(floor) < 0)
            throw new IllegalArgumentException("The corrected reading (" + corrected + ") cannot be below the earlier reading of " + floor
                    + ". A meter only counts up, so fix the earlier reading first.");
        if (lastService != null && corrected.compareTo(lastService) < 0)
            throw new IllegalStateException("The last service was recorded at " + lastService + ", above the corrected reading. Correct the service record first.");
        return why;
    }

    /** Changing hours to kilometres (or back) changes what every number means, so all three numbers are given again. */
    public static String checkChange(String oldType, String newType, BigDecimal current, BigDecimal lastService, BigDecimal interval, String reason) {
        if (newType.equals(oldType)) throw new IllegalArgumentException("The meter is already in " + word(newType) + ".");
        if (current == null || current.signum() < 0) throw new IllegalArgumentException("Give the current reading in " + word(newType) + ".");
        if (lastService == null || lastService.signum() < 0 || lastService.compareTo(current) > 0)
            throw new IllegalArgumentException("The last service reading must be between 0 and the current reading.");
        if (interval == null || interval.signum() <= 0) throw new IllegalArgumentException("Give a service interval in " + word(newType) + " (more than zero).");
        return EarthmovingRules.requireReason(reason, "changing the meter");
    }

    /** Most hours a machine can plausibly have on its meter; above this a reading is almost certainly mistyped. */
    public static final BigDecimal MAX_HOURS = new BigDecimal("200000");
    /** Same for a kilometre meter. */
    public static final BigDecimal MAX_KILOMETRES = new BigDecimal("5000000");

    /**
     * The numbers given when a machine is registered. All three are optional: no current reading means zero, no last
     * service means the machine starts counting from its current reading, no interval means the usual 250 hours.
     * Returns {current, lastService, interval} filled in.
     */
    public static BigDecimal[] checkStarting(String type, BigDecimal current, BigDecimal lastService, BigDecimal interval) {
        BigDecimal cap = KILOMETRES.equals(type) ? MAX_KILOMETRES : MAX_HOURS;
        BigDecimal cur = current == null ? BigDecimal.ZERO : current;
        if (cur.signum() < 0) throw new IllegalArgumentException("The current reading cannot be negative.");
        if (cur.compareTo(cap) > 0)
            throw new IllegalArgumentException("A current reading above " + cap.toPlainString() + " " + word(type) + " looks like a typing mistake. Check it.");
        BigDecimal last = lastService == null ? cur : lastService;
        if (last.signum() < 0 || last.compareTo(cur) > 0)
            throw new IllegalArgumentException("The last service reading must be between 0 and the current reading.");
        BigDecimal every = interval == null ? new BigDecimal("250") : interval;
        if (every.signum() <= 0) throw new IllegalArgumentException("The service interval must be more than zero " + word(type) + ".");
        if (every.compareTo(cap) > 0) throw new IllegalArgumentException("That service interval is too large. Check it.");
        return new BigDecimal[]{cur, last, every};
    }

    /** The fastest a kilometre meter can plausibly run on average, plus a little room for a first short trip. */
    private static final BigDecimal MAX_KM_PER_HOUR = new BigDecimal("120"), KM_ROOM = new BigDecimal("50"), HOURS_ROOM = BigDecimal.ONE;

    /**
     * A reading that went up by more than the machine could have run since the last one is almost always a typing slip
     * (12,450 for 1,245). An hour meter cannot count more hours than the clock has; a kilometre meter is capped at an
     * average speed. Returns null when the reading is believable (or there is nothing to compare with), else what to tell the person.
     */
    public static String implausibleJump(String type, BigDecimal previous, BigDecimal next, java.time.Instant previousAt, java.time.Instant now) {
        if (previous == null || next == null || previousAt == null || now == null) return null;
        BigDecimal rise = next.subtract(previous);
        if (rise.signum() <= 0) return null;
        BigDecimal elapsedHours = BigDecimal.valueOf(Math.max(0, java.time.Duration.between(previousAt, now).toMinutes())).divide(BigDecimal.valueOf(60), 2, java.math.RoundingMode.CEILING);
        BigDecimal most = KILOMETRES.equals(type) ? elapsedHours.multiply(MAX_KM_PER_HOUR).add(KM_ROOM) : elapsedHours.add(HOURS_ROOM);
        if (rise.compareTo(most) <= 0) return null;
        return "This reading is " + rise.stripTrailingZeros().toPlainString() + " " + unit(type) + " above the last one, but at most "
                + most.setScale(0, java.math.RoundingMode.CEILING).toPlainString() + " " + unit(type) + " are possible in the "
                + elapsedHours.setScale(0, java.math.RoundingMode.CEILING).toPlainString() + " hours since it was taken. Check for a typing slip. "
                + "If the reading is right, the last reading was wrong: ask a maintainer to correct it first.";
    }

    public static final int MIN_DISPUTE_REASON = 5;

    /** A reading reduced to what billing needs. */
    public record Point(UUID id, String meterType, BigDecimal reading, Instant recordedAt, UUID correctsId) {}

    /** The reading that stood at a moment: its id and figure. */
    public record Standing(UUID id, BigDecimal reading) {}

    /**
     * The machine's reading at a moment, after corrections. A correction takes the place, in time, of the reading it
     * replaces, so a period that ended before the correction was made still sees the corrected figure. Only readings of the
     * given meter type count. Null when nothing was recorded before that moment.
     */
    public static Standing standingBefore(List<Point> all, String meterType, Instant before) {
        Map<UUID, Point> byId = new HashMap<>();
        Set<UUID> replaced = new HashSet<>();
        for (Point p : all) {
            byId.put(p.id(), p);
            if (p.correctsId() != null) replaced.add(p.correctsId());
        }
        Point best = null;
        Instant bestAt = null;
        for (Point p : all) {
            if (!meterType.equals(p.meterType()) || replaced.contains(p.id())) continue;
            Instant at = placeInTime(p, byId);
            if (!at.isBefore(before)) continue;
            if (best == null || at.isAfter(bestAt) || (at.equals(bestAt) && p.recordedAt().isAfter(best.recordedAt()))) { best = p; bestAt = at; }
        }
        return best == null ? null : new Standing(best.id(), best.reading());
    }

    private static Instant placeInTime(Point p, Map<UUID, Point> byId) {
        Point cur = p;
        for (int i = 0; i < 10 && cur.correctsId() != null && byId.containsKey(cur.correctsId()); i++) cur = byId.get(cur.correctsId());
        return cur.recordedAt();
    }

    /** A dispute needs a reason that says something. */
    public static String checkDispute(String reason) {
        if (reason == null || reason.trim().length() < MIN_DISPUTE_REASON)
            throw new IllegalArgumentException("Say what is disputed about this reading (at least " + MIN_DISPUTE_REASON + " characters).");
        String r = reason.trim();
        if (r.length() > 500) throw new IllegalArgumentException("Keep the reason under 500 characters.");
        return r;
    }

    /** Confirming a reading as right ends the dispute; the note says why it stands. */
    public static String checkResolution(String note) {
        if (note == null || note.trim().length() < MIN_DISPUTE_REASON)
            throw new IllegalArgumentException("Say why the reading stands (at least " + MIN_DISPUTE_REASON + " characters).");
        String n = note.trim();
        if (n.length() > 500) throw new IllegalArgumentException("Keep the note under 500 characters.");
        return n;
    }
}
