package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Problem, change and major-incident records. */
public final class DeskRecordDtos {
    private DeskRecordDtos() {}

    public record Summary(UUID id, String kind, String number, String title, String status, String priority, String severity,
                          UUID ownerId, String ownerName, String changeType, String risk, Instant plannedStart, Instant plannedEnd,
                          String approvalStatus, long ticketCount, Instant createdAt, Instant updatedAt) {}

    public record LinkedTicket(UUID id, String ticketNumber, String subject, String status, String priority) {}

    public record Update(UUID id, String authorName, String kind, String body, Instant createdAt) {}

    public record Detail(Summary summary, String description, String rootCause, String workaround, String resolution, String review,
                         String implementationPlan, String backoutPlan, String testPlan, UUID approverId, String approverName,
                         String approvalComment, Instant approvedAt, String outcomeNote, Instant declaredAt, Instant resolvedAt,
                         Instant closedAt, List<LinkedTicket> tickets, long hiddenTickets, List<Update> updates,
                         List<String> conflicts, List<String> allowedNext, boolean canDecide, boolean planEditable) {}

    public record CreateRequest(String kind, String title, String description, String priority, String severity, UUID ownerId,
                                String changeType, String risk, Instant plannedStart, Instant plannedEnd,
                                String implementationPlan, String backoutPlan, String testPlan, UUID approverId,
                                List<UUID> ticketIds) {}

    /** A field left out (null) stays as it is. */
    public record UpdateRequest(String title, String description, String priority, String severity, UUID ownerId,
                                String rootCause, String workaround, String resolution, String review,
                                String changeType, String risk, Instant plannedStart, Instant plannedEnd,
                                String implementationPlan, String backoutPlan, String testPlan, UUID approverId) {}

    public record TransitionRequest(String status, String note) {}

    public record DecisionRequest(boolean approve, String comment) {}

    public record NoteRequest(String body) {}

    /** Either the ticket's id or its number (for example HD-2026-000123). */
    public record LinkRequest(UUID ticketId, String ticketNumber) {}

    /** A record a ticket belongs to, as shown on the ticket. */
    public record RecordRef(UUID id, String kind, String number, String title, String status) {}
}
