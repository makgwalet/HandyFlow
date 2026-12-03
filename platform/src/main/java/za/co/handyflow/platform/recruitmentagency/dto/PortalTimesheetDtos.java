package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What a client sees of a temp's week: the hours to confirm. Never the pay rate, the bill rate or what the temp is paid. */
public final class PortalTimesheetDtos {
    private PortalTimesheetDtos() {}

    /** {@code hours} is Monday first, seven values. {@code clientResponse} is CONFIRMED, DISPUTED or empty (not answered yet). */
    public record PortalTimesheet(UUID id, String candidateName, String roleTitle, LocalDate weekStart, List<BigDecimal> hours,
                                  BigDecimal totalHours, String notes, Instant submittedAt, String clientResponse,
                                  Instant clientResponseAt, String clientComment) {}

    public record DisputeRequest(String comment) {}
}
