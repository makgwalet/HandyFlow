package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Spreads open tasks over weeks per person, by due date and estimated hours. Pure. */
public final class CreCapacityRules {

    private CreCapacityRules() {}

    public static final BigDecimal DEFAULT_HOURS_PER_WEEK = new BigDecimal("40");

    /** One open task. {@code assignee} is null when nobody is assigned; {@code estimate} is null when none was given. */
    public record OpenTask(UUID assignee, LocalDate due, BigDecimal estimate) {}

    /** One person's load. {@code weeks[i]} is the estimated hours of tasks due in week i from the first Monday; late tasks, tasks with no date and
     *  tasks beyond the last week are kept apart so they are not hidden. */
    public record Load(UUID person, List<BigDecimal> weeks, BigDecimal overdue, BigDecimal later, BigDecimal noDate, int openTasks, int withoutEstimate, boolean overloaded) {}

    public static LocalDate monday(LocalDate d) { return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    /** Assigned people sorted by their heaviest week, heaviest first; the unassigned row (person null) is last. */
    public static List<Load> loads(List<OpenTask> tasks, LocalDate today, int weekCount, BigDecimal hoursPerWeek) {
        LocalDate first = monday(today);
        Map<UUID, Acc> byPerson = new LinkedHashMap<>();
        Acc unassigned = new Acc(weekCount);
        for (OpenTask t : tasks) {
            Acc a = t.assignee() == null ? unassigned : byPerson.computeIfAbsent(t.assignee(), k -> new Acc(weekCount));
            a.open++;
            BigDecimal h = t.estimate() == null ? BigDecimal.ZERO : t.estimate();
            if (t.estimate() == null) a.withoutEstimate++;
            if (t.due() == null) a.noDate = a.noDate.add(h);
            else if (t.due().isBefore(today)) a.overdue = a.overdue.add(h);
            else {
                long w = java.time.temporal.ChronoUnit.WEEKS.between(first, monday(t.due()));
                if (w >= weekCount) a.later = a.later.add(h); else a.weeks.set((int) w, a.weeks.get((int) w).add(h));
            }
        }
        List<Load> out = new ArrayList<>();
        byPerson.forEach((id, a) -> out.add(a.toLoad(id, hoursPerWeek)));
        out.sort(Comparator.comparing((Load l) -> l.weeks().stream().max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO)).reversed());
        if (unassigned.open > 0) out.add(unassigned.toLoad(null, hoursPerWeek));
        return out;
    }

    private static final class Acc {
        final List<BigDecimal> weeks = new ArrayList<>();
        BigDecimal overdue = BigDecimal.ZERO, later = BigDecimal.ZERO, noDate = BigDecimal.ZERO;
        int open, withoutEstimate;

        Acc(int n) { for (int i = 0; i < n; i++) weeks.add(BigDecimal.ZERO); }

        Load toLoad(UUID person, BigDecimal perWeek) {
            // The unassigned row is work nobody owns yet, so it is never "overloaded".
            boolean over = person != null && weeks.stream().anyMatch(w -> w.compareTo(perWeek) > 0);
            return new Load(person, List.copyOf(weeks), overdue, later, noDate, open, withoutEstimate, over);
        }
    }
}
