package za.co.handyflow.platform.admin.dto;

import za.co.handyflow.platform.desk.DeskPlatformFacade;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Shapes of the platform-admin inbox API. */
public final class PlatformInboxDtos {

    private PlatformInboxDtos() {}

    public record Staff(UUID id, String email, String fullName, String role, boolean canViewAttachments) {}

    public record InboxRow(DeskPlatformFacade.Summary ticket, String tenantName, String tenantSlug,
                           UUID assignedAdminId, String assignedAdminName, String escalation) {}

    public record InboxPage(List<InboxRow> items, long total, int page, int size) {}

    public record TenantContext(UUID id, String name, String slug, String email, String status, String usageTier,
                                List<String> activeModules) {}

    public record PlatformState(UUID assignedAdminId, String assignedAdminName, Instant assignedAt, String escalation,
                                Instant escalatedAt, String escalatedByName, String escalationReason) {}

    public record PlatformNote(UUID id, String authorName, String body, Instant createdAt) {}

    public record InboxDetail(DeskPlatformFacade.Detail ticket, TenantContext tenant, PlatformState platform,
                              List<PlatformNote> notes) {}

    public record AccessEntry(UUID id, String adminEmail, String action, String reason, String detail, Instant at) {}

    public record GrantRow(UUID adminUserId, String email, String fullName, String role, boolean canViewAttachments,
                           Instant grantedAt, Instant revokedAt) {}

    public record ReplyRequest(String message) {}
    public record AssignRequest(UUID assignToAdminId) {}
    public record EscalateRequest(String level, String reason) {}
    public record NoteRequest(String note) {}
    public record DownloadRequest(String reason) {}
    public record GrantRequest(Boolean canViewAttachments) {}
}
