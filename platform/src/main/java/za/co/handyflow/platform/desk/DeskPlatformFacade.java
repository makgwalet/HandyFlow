package za.co.handyflow.platform.desk;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The only way the HandyFlow platform-admin inbox reaches tenant Desk tickets. It is deliberately narrow:
 * <ul>
 *   <li>only tickets on the INTERNAL channel, never deleted, and never confidential (HR, payroll, legal, other);</li>
 *   <li>only the public conversation: a company's internal notes are never returned;</li>
 *   <li>files are listed by name only; their content is returned by {@link #attachment} alone, which the caller must
 *       authorise and log first;</li>
 *   <li>nothing else of a company's Desk (other tickets, knowledge, settings, teams) is reachable.</li>
 * </ul>
 * Who may call it, and the audit trail of every call, belong to the admin module.
 */
public interface DeskPlatformFacade {

    record Filter(UUID tenantId, String status, String priority, Integer minAgeDays, String text,
                  Set<UUID> onlyTicketIds, Set<UUID> excludeTicketIds, int page, int size) {}

    record Summary(UUID id, UUID tenantId, String ticketNumber, String subject, String priority, String status,
                   boolean slaBreached, String requesterName, Instant createdAt, Instant updatedAt, Instant dueAt) {}

    record Page(List<Summary> items, long total, int page, int size) {}

    record Comment(UUID id, String authorName, String authorType, String body, Instant createdAt) {}

    record FileInfo(UUID id, String name, String type, long size, String scanStatus, Instant createdAt) {}

    record Detail(Summary summary, String description, String requesterEmail, Instant firstResponseAt, Instant resolvedAt,
                  List<Comment> comments, List<FileInfo> files) {}

    record FileContent(String name, String contentType, byte[] data) {}

    Page search(Filter filter);

    /** Empty when the ticket does not exist or is outside what the inbox may see. */
    Optional<Detail> detail(UUID ticketId);

    /** A reply the company's staff and the requester see as coming from HandyFlow support. */
    void reply(UUID ticketId, String displayName, String body);

    /** Resolves the ticket and tells the company in its thread. Refuses with 400 when already resolved or closed. */
    void resolve(UUID ticketId);

    /** The file's content, and a line in the company's thread saying HandyFlow support opened it. */
    FileContent attachment(UUID ticketId, UUID attachmentId, String openedBy);
}
