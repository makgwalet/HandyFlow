package za.co.handyflow.platform.payrollbureau.dto;

import java.time.Instant;
import java.util.List;

public final class PayReportDtos {
    private PayReportDtos() {}

    /** type is text, date, money, number or days; it decides how a cell is shown. */
    public record Column(String key, String label, String type) {}

    public record Info(String key, String title, String description, boolean dateRange, boolean clientFilter) {}

    public record Report(String key, String title, String subtitle, List<Column> columns, List<List<Object>> rows,
                         List<Object> totals, List<String> notes, Instant generatedAt) {}
}
