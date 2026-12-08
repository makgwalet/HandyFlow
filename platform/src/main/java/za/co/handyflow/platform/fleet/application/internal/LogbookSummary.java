package za.co.handyflow.platform.fleet.application.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The numbers on a logbook, worked out once and shared by the PDF and the Excel file so the two can never disagree.
 *
 * <p>SARS reads the total distance as the odometer at the end of the year minus the odometer at the start. Whatever the
 * trips do not cover is private use. So when the odometer moved between two trips with nothing recorded, that distance is
 * shown as a "Not logged" row and counted as private. (The old version added up trip distances only, which hid
 * unrecorded driving and made business use look higher than it was.)
 *
 * <p>A logbook for one driver can only vouch for that driver's own trips, so gaps are not worked out for it.
 */
record LogbookSummary(
        Integer openingOdometer,
        Integer closingOdometer,
        int totalKm,
        int businessKm,
        int privateKm,
        int unloggedKm,
        double businessPercent,
        int tripCount,
        int overlapCount,
        boolean wholeVehicle,
        List<Line> lines
) {

    /** A finished trip, in the plain form the maths needs. */
    record Leg(Instant startAt, String driver, String type, String route, int startOdometer, Integer endOdometer) {}

    /** One row of the trip table. {@code notLogged} rows are odometer movement with no trip behind it. */
    record Line(Instant when, String driver, String type, String route,
                int open, Integer close, int businessKm, int privateKm, boolean notLogged) {}

    /** Legs must be in start-time order. {@code wholeVehicle} is false for a one-driver logbook. */
    static LogbookSummary from(List<Leg> legs, boolean wholeVehicle) {
        List<Leg> done = legs.stream().filter(l -> l.endOdometer() != null).toList();
        if (done.isEmpty()) {
            return new LogbookSummary(null, null, 0, 0, 0, 0, 0.0, 0, 0, wholeVehicle, List.of());
        }
        int opening = done.get(0).startOdometer();
        int closing = opening;
        int business = 0, priv = 0, unlogged = 0, overlaps = 0;
        Integer prevEnd = null;
        List<Line> lines = new ArrayList<>();

        for (Leg l : done) {
            int end = l.endOdometer();
            if (prevEnd != null) {
                if (l.startOdometer() > prevEnd && wholeVehicle) {
                    int gap = l.startOdometer() - prevEnd;
                    unlogged += gap;
                    priv += gap;
                    lines.add(new Line(l.startAt(), null, "NOT_LOGGED",
                            "Not logged: odometer moved " + gap + " km with no trip recorded",
                            prevEnd, l.startOdometer(), 0, gap, true));
                } else if (l.startOdometer() < prevEnd) {
                    overlaps++;
                }
            }
            int km = Math.max(0, end - l.startOdometer());
            boolean isBusiness = "BUSINESS".equalsIgnoreCase(l.type());
            if (isBusiness) business += km; else priv += km;
            lines.add(new Line(l.startAt(), l.driver(), l.type() == null ? "" : l.type().toUpperCase(), l.route(),
                    l.startOdometer(), end, isBusiness ? km : 0, isBusiness ? 0 : km, false));
            prevEnd = prevEnd == null ? end : Math.max(prevEnd, end);
            closing = Math.max(closing, end);
        }

        int total = business + priv;
        double pct = total > 0 ? Math.round(business * 1000.0 / total) / 10.0 : 0.0;
        return new LogbookSummary(opening, closing, total, business, priv, unlogged, pct,
                done.size(), overlaps, wholeVehicle, List.copyOf(lines));
    }
}
