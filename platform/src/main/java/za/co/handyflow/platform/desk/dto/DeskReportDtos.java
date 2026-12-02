package za.co.handyflow.platform.desk.dto;

import java.time.LocalDate;
import java.util.List;

public final class DeskReportDtos {
    private DeskReportDtos() {}

    public record Count(String label, long count) {}

    public record Ageing(String bucket, long count) {}

    public record CategoryRow(String category, long tickets, Double avgResolutionHours) {}

    public record AgentRow(String agent, long openNow, long resolved, Double avgResolutionHours) {}

    /** Needs the Enterprise reporting feature. */
    public record Advanced(Double avgFirstResponseHours, Double avgResolutionHours, Double medianResolutionHours,
                           Double csatAverage, long csatResponses, List<CategoryRow> categories, List<AgentRow> agents) {}

    public record Report(LocalDate from, LocalDate to, long created, long resolved, long openNow,
                         Integer slaMetPercent, long firstResponseBreaches,
                         List<LocalDate> days, List<Long> createdPerDay, List<Long> resolvedPerDay,
                         List<Count> byPriority, List<Count> byType, List<Count> byStatus, List<Ageing> ageing,
                         boolean advancedAvailable, Advanced advanced) {}
}
