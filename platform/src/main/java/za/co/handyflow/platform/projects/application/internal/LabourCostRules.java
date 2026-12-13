package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns approved time into labour cost: hours x the person's hourly rate on that project, posted to the project's labour budget line.
 * Pure: no database, so the choices below can be tested on their own.
 */
public final class LabourCostRules {
    private LabourCostRules() {}

    /** One resource assignment for a person: the task it is for (null = the whole project), its dates and its hourly rate. */
    public record Assignment(UUID taskId, LocalDate start, LocalDate end, BigDecimal hourlyRate) {}

    /** A budget line as far as these rules care. */
    public record Line(UUID id, String category, int sortOrder) {}

    /**
     * The rate that applies to time worked on {@code day} against {@code taskId}.
     * An assignment counts when its dates cover the day (no date = open) and it has a rate above zero.
     * One for the same task beats a project-wide one; among equals the latest start wins. Assignments for other tasks never apply.
     */
    public static Optional<BigDecimal> rate(List<Assignment> assignments, UUID taskId, LocalDate day) {
        return assignments.stream()
                .filter(a -> a.hourlyRate() != null && a.hourlyRate().signum() > 0)
                .filter(a -> a.start() == null || !a.start().isAfter(day))
                .filter(a -> a.end() == null || !a.end().isBefore(day))
                .filter(a -> a.taskId() == null || a.taskId().equals(taskId))
                .max(Comparator
                        .comparing((Assignment a) -> a.taskId() != null && a.taskId().equals(taskId))
                        .thenComparing(a -> a.start() == null ? LocalDate.MIN : a.start()))
                .map(Assignment::hourlyRate);
    }

    public static BigDecimal amount(BigDecimal hours, BigDecimal rate) {
        return hours.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** The first LABOUR line (by sort order). Empty when the project has no labour line: cost is then not posted, never invented. */
    public static Optional<UUID> labourLine(List<Line> lines) {
        return lines.stream()
                .filter(l -> "LABOUR".equalsIgnoreCase(l.category()))
                .min(Comparator.comparingInt(Line::sortOrder))
                .map(Line::id);
    }

    public static String idempotencyKey(UUID timeEntryId) {
        return "TIME:" + timeEntryId + ":approved";
    }
}
