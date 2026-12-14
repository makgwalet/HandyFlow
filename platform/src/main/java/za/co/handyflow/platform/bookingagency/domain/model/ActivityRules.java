package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The monthly activity report a client sees: what the agency booked for them. Pure: it takes plain rows and counts them.
 * "No-show rate" is no-shows out of bookings that were due to happen (completed + no-show), so cancelled and still-upcoming
 * bookings do not make it look better or worse than it is.
 */
public final class ActivityRules {

    private ActivityRules() {}

    public record Row(String status, LocalDateTime start, String service, String staff) {}
    public record Count(String name, int count) {}
    public record Summary(int total, int confirmed, int completed, int cancelled, int noShow, int noShowRatePercent,
                          List<Count> byService, List<Count> byStaff, int[] byWeekday, Integer busiestHour) {}

    /** Every row must already be in the month being reported. */
    public static Summary summarise(List<Row> rows) {
        int confirmed = 0, completed = 0, cancelled = 0, noShow = 0;
        Map<String, Integer> service = new HashMap<>();
        Map<String, Integer> staff = new HashMap<>();
        int[] weekday = new int[7];            // Monday = 0
        int[] hours = new int[24];
        for (Row r : rows) {
            switch (r.status()) {
                case "COMPLETED" -> completed++;
                case "CANCELLED" -> cancelled++;
                case "NO_SHOW" -> noShow++;
                default -> confirmed++;
            }
            if ("CANCELLED".equals(r.status())) continue;       // a cancelled booking was never worked
            service.merge(r.service() == null ? "Unknown" : r.service(), 1, Integer::sum);
            staff.merge(r.staff() == null ? "Unknown" : r.staff(), 1, Integer::sum);
            weekday[r.start().getDayOfWeek().getValue() - 1]++;
            hours[r.start().getHour()]++;
        }
        int due = completed + noShow;
        int rate = due == 0 ? 0 : (int) Math.round(noShow * 100.0 / due);
        Integer busiest = null;
        int best = 0;
        for (int h = 0; h < 24; h++) if (hours[h] > best) { best = hours[h]; busiest = h; }
        return new Summary(rows.size(), confirmed, completed, cancelled, noShow, rate, ranked(service), ranked(staff), weekday, busiest);
    }

    private static List<Count> ranked(Map<String, Integer> m) {
        List<Count> out = new ArrayList<>();
        m.forEach((k, v) -> out.add(new Count(k, v)));
        out.sort(Comparator.comparingInt(Count::count).reversed().thenComparing(Count::name));
        return out;
    }

    public static String weekdayName(int index) { return DayOfWeek.of(index + 1).name(); }
}
