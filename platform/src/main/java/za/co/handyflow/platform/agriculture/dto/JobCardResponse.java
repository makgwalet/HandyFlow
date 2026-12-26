package za.co.handyflow.platform.agriculture.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A job card with its checklist and hours. The list screens get the same shape with the lists left empty and only the counts filled. */
public record JobCardResponse(
        UUID id, UUID farmId, String title, String instructions, String taskType, String priority, String status, LocalDate dueDate,
        boolean overdue, UUID productionAreaId, UUID groupId, UUID cropCycleId,
        UUID assignedTo, String assignedToName, Instant assignedAt, Instant startedAt, Instant submittedAt, String completionNote,
        Instant approvedAt, String approvedByName, Instant returnedAt, String returnReason, Instant cancelledAt, String cancelReason,
        int itemsTotal, int itemsDone, BigDecimal hoursTotal,
        List<Item> items, List<Time> time, String createdByName, Instant createdAt, Instant updatedAt) {

    public record Item(UUID id, int position, String text, boolean done, Instant doneAt, String doneByName) {}

    public record Time(UUID id, UUID workerId, String workerName, LocalDate workDate, BigDecimal hours, String note) {}
}
