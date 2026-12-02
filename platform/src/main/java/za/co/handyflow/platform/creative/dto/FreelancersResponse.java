package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A job's freelancers, all in rand excluding VAT. {@code approvedCost} is what counts towards the job's cost; {@code pendingCost} is entries waiting for
 * approval, at the rate on the freelancer now. {@code editable} is false once the job is cancelled or invoiced.
 */
public record FreelancersResponse(boolean editable, BigDecimal approvedCost, BigDecimal pendingCost, List<Freelancer> freelancers) {

    public record Freelancer(UUID id, String name, String skill, String rateType, BigDecimal rate, String currency, BigDecimal exchangeRate, String notes,
                             BigDecimal approvedUnits, BigDecimal pendingUnits, BigDecimal billableUnits, BigDecimal nonBillableUnits,
                             BigDecimal approvedCost, BigDecimal pendingCost, List<Entry> entries, List<Document> documents) {}

    public record Entry(UUID id, LocalDate workDate, BigDecimal units, String description, boolean billable, boolean approved, Instant approvedAt, BigDecimal cost) {}

    public record Document(UUID id, String fileName, long fileSize, Instant uploadedAt) {}
}
