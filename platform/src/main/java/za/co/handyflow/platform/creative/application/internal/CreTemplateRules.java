package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Turning a template into dated stages and tasks, and a job's plan into template items. Pure. */
public final class CreTemplateRules {

    private CreTemplateRules() {}

    public static final int MAX_ITEMS = 100;
    public static final int MAX_TEMPLATES = 200;
    public static final int MAX_OFFSET_DAYS = 730;

    public record Item(String stage, String title, BigDecimal estimatedHours, Integer dayOffset) {}

    /** A stage with its due date: the latest due date of its tasks, or none. */
    public record Stage(String title, LocalDate due, List<Task> tasks) {}

    public record Task(String title, BigDecimal estimatedHours, LocalDate due) {}

    /** The tasks with no stage, then each stage in order of first appearance. */
    public record Applied(List<Task> loose, List<Stage> stages) {}

    /** The problem with these items, or null when they are fine. */
    public static String problem(List<Item> items) {
        if (items == null || items.isEmpty()) return "Add at least one task.";
        if (items.size() > MAX_ITEMS) return "A template can have at most " + MAX_ITEMS + " tasks.";
        for (Item i : items) {
            if (i.title() == null || i.title().isBlank()) return "Every task needs a name.";
            if (i.title().length() > 255 || (i.stage() != null && i.stage().length() > 255)) return "Task and stage names are limited to 255 characters.";
            if (i.estimatedHours() != null && (i.estimatedHours().signum() <= 0 || i.estimatedHours().compareTo(new BigDecimal("999")) > 0)) return "Estimated hours must be more than 0 and at most 999.";
            if (i.dayOffset() != null && (i.dayOffset() < 0 || i.dayOffset() > MAX_OFFSET_DAYS)) return "Days after the start must be between 0 and " + MAX_OFFSET_DAYS + ".";
        }
        return null;
    }

    public static Applied apply(List<Item> items, LocalDate start) {
        List<Task> loose = new ArrayList<>();
        Map<String, List<Task>> stages = new LinkedHashMap<>();
        for (Item i : items) {
            Task t = new Task(i.title().trim(), i.estimatedHours(), i.dayOffset() == null ? null : start.plusDays(i.dayOffset()));
            String stage = i.stage() == null || i.stage().isBlank() ? null : i.stage().trim();
            if (stage == null) loose.add(t); else stages.computeIfAbsent(stage, k -> new ArrayList<>()).add(t);
        }
        List<Stage> out = new ArrayList<>();
        stages.forEach((title, tasks) -> out.add(new Stage(title, tasks.stream().map(Task::due).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null), tasks)));
        return new Applied(loose, out);
    }

    /** A plan's task: its stage title (null when loose), name, estimate and due date. */
    public record PlanTask(String stage, String title, BigDecimal estimatedHours, LocalDate due) {}

    /** Offsets are counted from the earliest due date in the plan, so the first dated task is day 0. Undated tasks stay undated. */
    public static List<Item> fromPlan(List<PlanTask> tasks) {
        LocalDate earliest = tasks.stream().map(PlanTask::due).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
        List<Item> out = new ArrayList<>();
        for (PlanTask t : tasks) {
            Integer offset = t.due() == null || earliest == null ? null : (int) java.time.temporal.ChronoUnit.DAYS.between(earliest, t.due());
            out.add(new Item(t.stage(), t.title(), t.estimatedHours(), offset));
        }
        return out;
    }
}
