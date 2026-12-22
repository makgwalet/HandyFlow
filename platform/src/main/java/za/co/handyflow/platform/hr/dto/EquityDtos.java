package za.co.handyflow.platform.hr.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class EquityDtos {

    private EquityDtos() {}

    public record Row(String level, String label, Map<String, Integer> counts, int total, int disabled) {}

    public record Profile(LocalDate asOf, List<String> columns, List<Row> rows, int peopleWithoutLevel, int peopleNotRecorded, List<String> notes) {}

    public record Person(UUID employeeId, String employeeName, String jobTitle, String department, String level) {}

    public record LevelRequest(String level) {}

    /** People who joined (recruitment) and left (terminations) between two dates, in the same grid as the profile. */
    public record Movement(LocalDate from, LocalDate to, List<String> columns, List<Row> recruitment, List<Row> terminations, List<String> notes) {}

    public record PayGroup(String level, String label, String column, int count, java.math.BigDecimal highest, java.math.BigDecimal lowest,
                           java.math.BigDecimal mean, java.math.BigDecimal median) {}

    public record Pay(LocalDate asOf, List<PayGroup> groups, int notCounted, List<String> notes) {}
}
