package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** Turns daily usage snapshots into one line per month. Pure, so it is tested without Spring. */
public final class UsageRules {
    private UsageRules() {}

    public record Point(LocalDate date, int activeClients, int staffUsers, int portalUsers, int branches, int feeNotesMonth,
                        int taxDocumentsMonth, int docRequestsMonth, int documentsStored, long storageBytes) {}

    /**
     * One row per calendar month. Counts of things that exist at a point in time (clients, users, documents, storage) are
     * reported at their highest in the month, since that is what a seat or tier would have had to cover. Counts of things
     * done in the month (fee notes, tax documents, requests) are the month's final figure.
     */
    public record Month(YearMonth month, int days, int peakActiveClients, int peakStaffUsers, int peakPortalUsers, int branches,
                        int feeNotes, int taxDocuments, int docRequests, int peakDocumentsStored, long peakStorageBytes) {}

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
                    last.branches(), last.feeNotesMonth(), last.taxDocumentsMonth(), last.docRequestsMonth(),
                    ps.stream().mapToInt(Point::documentsStored).max().orElse(0),
                    ps.stream().mapToLong(Point::storageBytes).max().orElse(0)));
        }
        return out;
    }

    /** "12.4 MB", "3.20 GB". Decimal units, as storage is usually priced. */
    public static String bytesText(long bytes) {
        if (bytes < 1_000) return bytes + " B";
        double v = bytes;
        String[] u = {"KB", "MB", "GB", "TB"};
        int i = -1;
        while (v >= 1_000 && i < u.length - 1) { v /= 1_000; i++; }
        return (v >= 100 ? String.format("%.0f", v) : v >= 10 ? String.format("%.1f", v) : String.format("%.2f", v)) + " " + u[i];
    }
}
