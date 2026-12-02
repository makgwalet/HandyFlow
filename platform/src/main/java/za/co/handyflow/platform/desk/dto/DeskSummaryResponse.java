package za.co.handyflow.platform.desk.dto;

public record DeskSummaryResponse(
        long openCount,
        long inProgressCount,
        long waitingCount,
        long resolvedCount,
        long urgentOpen,
        long slaBreachedCount,
        long helpdeskCount,
        long internalCount,
        Double slaCompliancePercent,   // share of tickets resolved in the last 30 days on or before their deadline; null when none
        long resolvedLast30Days
) {}
