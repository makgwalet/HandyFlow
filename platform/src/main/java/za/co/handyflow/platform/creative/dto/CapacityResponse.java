package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Open work per person by the week it is due. {@code weekStarts} are Mondays. {@code person} is empty on the row of tasks nobody is assigned to.
 * {@code loggedThisWeek} is hours logged this week by that person on any job. {@code truncated}: more open tasks exist than were read.
 */
public record CapacityResponse(List<LocalDate> weekStarts, BigDecimal hoursPerWeek, boolean truncated, List<Row> rows) {
    public record Row(UUID person, List<BigDecimal> weeks, BigDecimal overdue, BigDecimal later, BigDecimal noDate, int openTasks, int tasksWithoutEstimate,
                      boolean overloaded, BigDecimal loggedThisWeek) {}
}
