package za.co.handyflow.platform.desk.dto;

import java.time.LocalDate;
import java.util.List;

/** The company's working time for SLA clocks. Times are "HH:mm", days are MON..SUN. Used for reading and saving. */
public record BusinessCalendarDto(
        String timeZone,
        String workStart,
        String workEnd,
        List<String> workDays,
        boolean useBusinessHours,
        List<Holiday> holidays
) {
    public record Holiday(LocalDate date, String name) {}
}
