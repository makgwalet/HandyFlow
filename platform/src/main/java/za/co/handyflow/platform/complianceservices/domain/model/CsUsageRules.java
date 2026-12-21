package za.co.handyflow.platform.complianceservices.domain.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** Turns daily usage snapshots into one line per month. Pure, so it is tested without Spring. */
public final class CsUsageRules {

    private CsUsageRules() {}

    public record Point(LocalDate date, int activeClients, int staffUsers, int portalUsers, int activeAgreements, int smsMonth, int quotesMonth) {}

    /**
     * Things that exist at a point in time (clients, staff, portal users, agreements) are reported at their highest in the month, since that is
     * what a plan would have had to cover. Things done in the month (text messages, quotes) are the month's final figure.
     */
    public record Month(YearMonth month, int days, int peakActiveClients, int peakStaffUsers, int peakPortalUsers, int peakActiveAgreements, int smsSent, int quotes) {}

    public static List<Month> byMonth(List<Point> points) {
        Map<YearMonth, List<Point>> grouped = new TreeMap<>();
        for (Point p : points) grouped.computeIfAbsent(YearMonth.from(p.date()), k -> new ArrayList<>()).add(p);
        List<Month> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            List<Point> ps = new ArrayList<>(e.getValue());
            ps.sort(Comparator.comparing(Point::date));
            Point last = ps.get(ps.size() - 1);
            out.add(new Month(e.getKey(), ps.size(),
                    ps.stream().mapToInt(Point::activeClients).max().orElse(0),
                    ps.stream().mapToInt(Point::staffUsers).max().orElse(0),
                    ps.stream().mapToInt(Point::portalUsers).max().orElse(0),
                    ps.stream().mapToInt(Point::activeAgreements).max().orElse(0),
                    last.smsMonth(), last.quotesMonth()));
        }
        return out;
    }
}
