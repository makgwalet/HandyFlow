package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Who is booked how much, week by week, across projects. An allocation is a percentage of a person's time between two dates;
 * a person is over-booked in a week when the allocations touching that week add up to more than 100 %. Free of Spring, tested alone.
 */
public final class CapacityRules {

    private CapacityRules() {}

    public static final int MIN_WEEKS = 4, MAX_WEEKS = 26, DEFAULT_WEEKS = 12;

    /** One booking. {@code personKey} identifies the person across projects (their user id, else their lower-cased name). */
    public record Alloc(String personKey, String personName, String role, UUID projectId, String projectLabel, BigDecimal pct, LocalDate start, LocalDate end) {}

    public record Share(UUID projectId, String projectLabel, int pct) {}

    public record Week(LocalDate start, int pct, String level, List<Share> shares) {}

    public record Person(String key, String name, String role, int peak, int overWeeks, List<Week> weeks) {}

    public static LocalDate mondayOf(LocalDate d) { return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    public static int clampWeeks(Integer weeks) {
        if (weeks == null) return DEFAULT_WEEKS;
        return Math.max(MIN_WEEKS, Math.min(MAX_WEEKS, weeks));
    }

    /** NONE (nothing booked), LOW (up to 50), OK (up to 80), FULL (up to 100), OVER (above 100). */
    public static String level(int pct) {
        if (pct <= 0) return "NONE";
        if (pct <= 50) return "LOW";
        if (pct <= 80) return "OK";
        if (pct <= 100) return "FULL";
        return "OVER";
    }

    /** Most booked people first. An allocation with no end date runs on; one with no start date is left out (the caller fills dates from the project). */
    public static List<Person> build(List<Alloc> allocs, LocalDate from, int weeks) {
        LocalDate first = mondayOf(from);
        Map<String, List<Alloc>> byPerson = new LinkedHashMap<>();
        for (Alloc a : allocs) {
            if (a.start() == null || a.pct() == null || a.pct().signum() <= 0) continue;
            if (a.end() != null && a.end().isBefore(a.start())) continue;
            byPerson.computeIfAbsent(a.personKey(), k -> new ArrayList<>()).add(a);
        }
        List<Person> out = new ArrayList<>();
        for (List<Alloc> mine : byPerson.values()) {
            List<Week> ws = new ArrayList<>();
            int peak = 0, over = 0;
            for (int i = 0; i < weeks; i++) {
                LocalDate ws0 = first.plusWeeks(i), we = ws0.plusDays(6);
                Map<UUID, Share> shares = new LinkedHashMap<>();
                int total = 0;
                for (Alloc a : mine) {
                    if (a.start().isAfter(we) || (a.end() != null && a.end().isBefore(ws0))) continue;
                    int p = a.pct().setScale(0, java.math.RoundingMode.HALF_UP).intValue();
                    total += p;
                    shares.merge(a.projectId(), new Share(a.projectId(), a.projectLabel(), p), (x, y) -> new Share(x.projectId(), x.projectLabel(), x.pct() + y.pct()));
                }
                ws.add(new Week(ws0, total, level(total), new ArrayList<>(shares.values())));
                peak = Math.max(peak, total);
                if (total > 100) over++;
            }
            if (peak == 0) continue;
            Alloc a0 = mine.get(0);
            out.add(new Person(a0.personKey(), a0.personName(), a0.role(), peak, over, ws));
        }
        out.sort(Comparator.comparingInt(Person::peak).reversed().thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }
}
