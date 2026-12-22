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
}
