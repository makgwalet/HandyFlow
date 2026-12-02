package za.co.handyflow.platform.desk.dto;

import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Action;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DeskAutomationDtos {
    private DeskAutomationDtos() {}

    public record RuleRequest(String name, Boolean active, Integer sortOrder, String trigger, String channel, String ticketType,
                              String priority, UUID categoryId, String textContains, String newStatus, List<Action> actions) {}

    public record RuleView(UUID id, String name, boolean active, int sortOrder, String trigger, String channel, String ticketType,
                           String priority, UUID categoryId, String textContains, String newStatus, List<Action> actions, Instant updatedAt) {}

    public record RunView(UUID id, String ruleName, UUID ticketId, String ticketNumber, String trigger, String outcome, String detail, Instant createdAt) {}
}
