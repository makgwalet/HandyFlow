package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class TrainingReportDtos {
    private TrainingReportDtos() {}

    /** One person on one session, with the occupational level only. */
    public record Line(String employeeNumber, String name, String level, String courseCode, String courseTitle, LocalDate on, BigDecimal hours, BigDecimal cost, String status) {}

    public record LevelTotal(String level, String label, int people, int events, BigDecimal hours, BigDecimal cost) {}

    public record CourseTotal(String courseCode, String courseTitle, int people, BigDecimal hours, BigDecimal cost) {}

    public record Worksheet(LocalDate from, LocalDate to, List<String> columns, List<EquityDtos.Row> peopleGrid, List<EquityDtos.Row> eventsGrid, List<LevelTotal> levels,
                            List<CourseTotal> courses, int people, int events, BigDecimal totalHours, BigDecimal totalCost, List<Line> lines, List<String> notes) {}
}
