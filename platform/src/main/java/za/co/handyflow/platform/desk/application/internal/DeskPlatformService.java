package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.desk.DeskPlatformFacade;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** See {@link DeskPlatformFacade}. Every statement here repeats the same three conditions: INTERNAL channel, not deleted, not confidential. */
@Service
@RequiredArgsConstructor
class DeskPlatformService implements DeskPlatformFacade {

    static final String VISIBLE = "t.channel = 'INTERNAL' AND t.deleted_at IS NULL AND t.restricted = FALSE";
    static final int MAX_IDS = 2000;

    private final JdbcTemplate jdbc;
    private final DeskAttachmentService attachments;

    private static final String SUMMARY_COLS = "t.id, t.tenant_id, t.ticket_number, t.subject, t.priority, t.status, t.sla_breached, "
            + "t.requester_name, t.created_at, t.updated_at, t.due_at";

    private static Summary summary(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Summary(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getBoolean(7), rs.getString(8), rs.getTimestamp(9).toInstant(), rs.getTimestamp(10).toInstant(),
                rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toInstant());
    }

    private static String marks(int n) {
        return String.join(",", java.util.Collections.nCopies(n, "?"));
    }

    @Override
    @Transactional(readOnly = true)
    public Page search(Filter f) {
        StringBuilder where = new StringBuilder(" WHERE " + VISIBLE);
        List<Object> args = new ArrayList<>();
        if (f.tenantId() != null) { where.append(" AND t.tenant_id = ?"); args.add(f.tenantId()); }
        if (f.status() != null && !f.status().isBlank()) { where.append(" AND t.status = ?"); args.add(f.status().toUpperCase()); }
        if (f.priority() != null && !f.priority().isBlank()) { where.append(" AND t.priority = ?"); args.add(f.priority().toUpperCase()); }
        if (f.minAgeDays() != null && f.minAgeDays() > 0) {
            where.append(" AND t.created_at <= now() - (? * INTERVAL '1 day')");
            args.add(f.minAgeDays());
        }
        if (f.text() != null && !f.text().isBlank()) {
            String like = "%" + f.text().strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" AND (t.subject ILIKE ? OR t.ticket_number ILIKE ? OR t.requester_name ILIKE ?)");
            args.add(like); args.add(like); args.add(like);
        }
        if (f.onlyTicketIds() != null) {
            if (f.onlyTicketIds().isEmpty()) return new Page(List.of(), 0, f.page(), f.size());
            where.append(" AND t.id IN (").append(marks(Math.min(f.onlyTicketIds().size(), MAX_IDS))).append(")");
            f.onlyTicketIds().stream().limit(MAX_IDS).forEach(args::add);
        }
        if (f.excludeTicketIds() != null && !f.excludeTicketIds().isEmpty()) {
            where.append(" AND t.id NOT IN (").append(marks(Math.min(f.excludeTicketIds().size(), MAX_IDS))).append(")");
            f.excludeTicketIds().stream().limit(MAX_IDS).forEach(args::add);
        }
        int size = Math.max(1, Math.min(f.size(), 100)), page = Math.max(0, f.page());
        Long total = jdbc.queryForObject("SELECT count(*) FROM desk_tickets t" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<Summary> items = jdbc.query("SELECT " + SUMMARY_COLS + " FROM desk_tickets t" + where
                + " ORDER BY CASE t.priority WHEN 'URGENT' THEN 1 WHEN 'HIGH' THEN 2 WHEN 'NORMAL' THEN 3 ELSE 4 END, t.created_at LIMIT ? OFFSET ?",
                DeskPlatformService::summary, pageArgs.toArray());
        return new Page(items == null ? List.of() : items, total == null ? 0 : total, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Detail> detail(UUID ticketId) {
        List<Summary> s = jdbc.query("SELECT " + SUMMARY_COLS + " FROM desk_tickets t WHERE t.id = ? AND " + VISIBLE,
                DeskPlatformService::summary, ticketId);
        if (s == null || s.isEmpty()) return Optional.empty();
        List<Object[]> extra = jdbc.query("SELECT description, requester_email, first_response_at, resolved_at FROM desk_tickets WHERE id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2),
                        rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant(),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()}, ticketId);
        Object[] x = extra.get(0);
        // Only the public conversation. A company's internal notes stay private to its own staff.
        List<Comment> comments = jdbc.query("SELECT id, author_name, author_type, body, created_at FROM desk_comments "
                        + "WHERE ticket_id = ? AND is_internal = FALSE ORDER BY created_at",
                (rs, i) -> new Comment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()),
                ticketId);
        List<FileInfo> files = jdbc.query("SELECT id, file_name, file_type, file_size, scan_status, created_at FROM desk_attachments "
                        + "WHERE ticket_id = ? AND storage_key IS NOT NULL ORDER BY created_at",
                (rs, i) -> new FileInfo(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5),
                        rs.getTimestamp(6).toInstant()), ticketId);
        return Optional.of(new Detail(s.get(0), (String) x[0], (String) x[1], (java.time.Instant) x[2], (java.time.Instant) x[3],
                comments == null ? List.of() : comments, files == null ? List.of() : files));
    }

    private Summary require(UUID ticketId) {
        List<Summary> s = jdbc.query("SELECT " + SUMMARY_COLS + " FROM desk_tickets t WHERE t.id = ? AND " + VISIBLE,
                DeskPlatformService::summary, ticketId);
        if (s == null || s.isEmpty()) throw new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return s.get(0);
    }

    @Override
    @Transactional
    public void reply(UUID ticketId, String displayName, String body) {
        Summary t = require(ticketId);
        if ("CLOSED".equals(t.status()) || "RESOLVED".equals(t.status())) {
            throw new HandyFlowException("Cannot reply to a " + t.status() + " ticket", HttpStatus.BAD_REQUEST, "TICKET_CLOSED");
        }
        String text = body == null ? "" : body.strip();
        if (text.isEmpty() || text.length() > 10000) {
            throw new HandyFlowException("A reply needs text of up to 10000 characters", HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        }
        String name = displayName == null || displayName.isBlank() ? "HandyFlow Support" : displayName.strip();
        jdbc.update("INSERT INTO desk_comments (id, ticket_id, tenant_id, author_name, author_type, is_internal, body, created_at) "
                + "VALUES (gen_random_uuid(), ?, ?, ?, 'TEAM', FALSE, ?, NOW())", ticketId, t.tenantId(), name, text);
        jdbc.update("UPDATE desk_tickets SET first_response_at = COALESCE(first_response_at, NOW()), updated_at = NOW() WHERE id = ?", ticketId);
    }

    @Override
    @Transactional
    public void resolve(UUID ticketId) {
        Summary t = require(ticketId);
        if ("CLOSED".equals(t.status()) || "RESOLVED".equals(t.status())) {
            throw new HandyFlowException("Ticket is already " + t.status(), HttpStatus.BAD_REQUEST, "ALREADY_RESOLVED");
        }
        jdbc.update("UPDATE desk_tickets SET status = 'RESOLVED', resolved_at = NOW(), updated_at = NOW() WHERE id = ?", ticketId);
        jdbc.update("INSERT INTO desk_comments (id, ticket_id, tenant_id, author_name, author_type, is_internal, body, created_at) "
                + "VALUES (gen_random_uuid(), ?, ?, 'HandyFlow Support', 'SYSTEM', FALSE, 'Ticket resolved by the HandyFlow support team.', NOW())",
                ticketId, t.tenantId());
    }

    @Override
    @Transactional
    public FileContent attachment(UUID ticketId, UUID attachmentId, String openedBy) {
        Summary t = require(ticketId);
        za.co.handyflow.platform.desk.dto.AttachmentFile f = attachments.downloadForPlatform(t.tenantId(), ticketId, attachmentId);
        jdbc.update("INSERT INTO desk_comments (id, ticket_id, tenant_id, author_name, author_type, is_internal, body, created_at) "
                + "VALUES (gen_random_uuid(), ?, ?, 'System', 'SYSTEM', FALSE, ?, NOW())",
                ticketId, t.tenantId(), "HandyFlow support (" + (openedBy == null ? "staff" : openedBy) + ") opened the file " + f.fileName() + ".");
        return new FileContent(f.fileName(), f.contentType(), f.bytes());
    }
}
