package za.co.handyflow.platform.fleet.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Works out trips from a vehicle's tracker fixes (audit E7). Pure.
 * <ul>
 *   <li>A fix is "active" when the ignition is on. If the tracker never sends ignition in this batch, speed at or above
 *       {@link Params#movingKph} counts instead.</li>
 *   <li>A trip ends when no active fix has been seen for {@link Params#stopMinutes}. A shorter stop (a fuel or toll stop) stays inside
 *       the trip, so one journey is not cut in two.</li>
 *   <li>A trip shorter than {@link Params#minMinutes} or {@link Params#minKm} is dropped (moving the truck in the yard).</li>
 *   <li>Distance is the tracker's odometer difference. Without an odometer at both ends there is no distance and no trip is suggested:
 *       a logbook trip needs odometers, and these are never invented.</li>
 * </ul>
 * A suggestion is not a logbook entry. The office confirms it as Business, Private or Commute, or dismisses it.
 */
public final class TripDerivationRules {
    private TripDerivationRules() {}

    public record Fix(Instant at, double lat, double lng, Double speedKph, Double odometerKm, Boolean ignitionOn) {}

    public record Params(int stopMinutes, int minMinutes, int minKm, double movingKph) {
        public static Params defaults() { return new Params(15, 3, 2, 5.0); }
    }

    public record Segment(Instant start, Instant end, double startLat, double startLng, double endLat, double endLng,
                          int startOdometer, int endOdometer) {
        public int distanceKm() { return endOdometer - startOdometer; }
    }

    public static List<Segment> derive(List<Fix> fixes, Params p) {
        List<Fix> ordered = new ArrayList<>(fixes);
        ordered.sort(Comparator.comparing(Fix::at));
        boolean useIgnition = ordered.stream().anyMatch(f -> f.ignitionOn() != null);
        Duration stop = Duration.ofMinutes(p.stopMinutes());

        List<Segment> out = new ArrayList<>();
        List<Fix> current = new ArrayList<>();   // active fixes of the trip being built
        Fix lastActive = null;
        for (Fix f : ordered) {
            if (lastActive != null && Duration.between(lastActive.at(), f.at()).compareTo(stop) >= 0) {
                close(current, p, out);
                current = new ArrayList<>();
                lastActive = null;
            }
            if (active(f, useIgnition, p)) {
                current.add(f);
                lastActive = f;
            }
        }
        close(current, p, out);
        return out;
    }

    private static boolean active(Fix f, boolean useIgnition, Params p) {
        if (useIgnition) return Boolean.TRUE.equals(f.ignitionOn());
        return f.speedKph() != null && f.speedKph() >= p.movingKph();
    }

    private static void close(List<Fix> active, Params p, List<Segment> out) {
        if (active.isEmpty()) return;
        Fix first = active.get(0), last = active.get(active.size() - 1);
        Fix startOdo = null, endOdo = null;
        for (Fix f : active) if (usable(f.odometerKm())) { if (startOdo == null) startOdo = f; endOdo = f; }
        if (startOdo == null || endOdo == null) return;
        int a = (int) Math.floor(startOdo.odometerKm()), b = (int) Math.floor(endOdo.odometerKm());
        if (b < a) return;   // a device odometer that went backwards is not trusted
        if (Duration.between(first.at(), last.at()).toMinutes() < p.minMinutes()) return;
        if (b - a < p.minKm()) return;
        out.add(new Segment(first.at(), last.at(), first.lat(), first.lng(), last.lat(), last.lng(), a, b));
    }

    private static boolean usable(Double km) { return km != null && !km.isNaN() && !km.isInfinite() && km > 0; }

    /** Why the settings can't be saved, or null. */
    public static String paramsProblem(Params p) {
        if (p.stopMinutes() < 5 || p.stopMinutes() > 120) return "A stop must be between 5 and 120 minutes.";
        return null;
    }
}
