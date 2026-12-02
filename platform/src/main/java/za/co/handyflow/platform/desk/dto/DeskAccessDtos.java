package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Teams (queues) and confidential-ticket access. */
public final class DeskAccessDtos {
    private DeskAccessDtos() {}

    public record PersonDto(UUID userId, String name) {}

    public record TeamDto(UUID id, String name, boolean active, List<PersonDto> members) {}

    public record SaveTeamRequest(@NotBlank @Size(max = 100) String name, Boolean active, List<UUID> memberIds) {}

    /** teamId null takes the ticket out of its team. */
    public record SetTeamRequest(UUID teamId) {}

    public record RestrictionRequest(boolean restricted, String category, List<UUID> accessUserIds) {}

    /** canChange: whether the signed-in person may change the restriction (creator, assignee, or confidential permission). */
    public record RestrictionDto(boolean restricted, String category, List<PersonDto> accessList, boolean canChange) {}

    public record AccessLogEntry(String userName, String action, java.time.Instant at) {}
}
