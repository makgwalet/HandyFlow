package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.MessageRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.dto.AgencyMessageResponse;
import za.co.handyflow.platform.bookingagency.dto.TakeMessageRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Messages the agency takes for a client. Every read and write is scoped by tenant AND client. Taking a message saves it first, then emails
 * the client's contact after the save. A message can be read in the client portal (NEW becomes READ with one UPDATE, so a double click is
 * harmless), closed by staff, and is nudged by email while it stays unread (see {@link MessageRules#nudgeDue}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAgencyMessageService {

    private static final int LIST_LIMIT = 100;

    private final JdbcTemplate jdbc;
    private final BookAgencyClientRepository clientRepo;
    private final AgencyDocumentService documents;
    private final AgencyMailer mailer;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;

    private static final String COLS = "id, client_id, caller_name, caller_phone, caller_email, body, urgency, status, taken_by_name, taken_at, emailed_at, read_at, read_by, nudge_count, closed_at, closed_by_name";

    private static final RowMapper<AgencyMessageResponse> MAP = (rs, i) -> new AgencyMessageResponse(
            rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getString("caller_name"), rs.getString("caller_phone"),
            rs.getString("caller_email"), rs.getString("body"), rs.getString("urgency"), rs.getString("status"), rs.getString("taken_by_name"),
            at(rs.getTimestamp("taken_at")), at(rs.getTimestamp("emailed_at")), at(rs.getTimestamp("read_at")), rs.getString("read_by"),
            rs.getInt("nudge_count"), at(rs.getTimestamp("closed_at")), rs.getString("closed_by_name"));

    private static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }

    /** Saves a message for a client and emails the client's contact. A missing contact email is not an error: staff see "not emailed". */
    @Transactional
    public AgencyMessageResponse take(TenantId tenantId, UUID clientId, TakeMessageRequest req, UUID userId, String userName) {
        BookAgencyClient client = requireClient(tenantId, clientId);
        String problem = MessageRules.problem(req.callerName(), req.callerPhone(), req.callerEmail(), req.body());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_MESSAGE");
        UUID id = UUID.randomUUID();
        String urgency = MessageRules.urgency(req.urgency());
        jdbc.update("""
                INSERT INTO booka_messages (id, tenant_id, client_id, caller_name, caller_phone, caller_email, body, urgency, taken_by, taken_by_name)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, id, tenantId.getValue(), clientId, req.callerName().trim(), blankToNull(req.callerPhone()), blankToNull(req.callerEmail()),
                req.body().trim(), urgency, userId, userName);
        AgencyMessageResponse saved = find(tenantId.getValue(), clientId, id);
        if (mailer.message(client, documents.identity(tenantId), saved.callerName(), saved.callerPhone(), saved.callerEmail(), saved.body(),
                MessageRules.URGENT.equals(urgency), saved.takenAt(), 0)) {
            jdbc.update("UPDATE booka_messages SET emailed_at = now() WHERE id = ?", id);
        }
        accessLog.did(tenantId, clientId, null, AccessLogService.MESSAGE_TAKEN, "Message from " + saved.callerName() + (MessageRules.URGENT.equals(urgency) ? " (urgent)" : ""));
        return find(tenantId.getValue(), clientId, id);
    }

    /** Newest first, at most 100. {@code openOnly} leaves out closed messages. */
    @Transactional(readOnly = true)
    public List<AgencyMessageResponse> list(TenantId tenantId, UUID clientId, boolean openOnly) {
        requireClient(tenantId, clientId);
        accessLog.viewed(tenantId, clientId, AccessLogService.MESSAGES_VIEW, "Messages");
        return listFor(tenantId.getValue(), clientId, openOnly);
    }

    /** The same list for the portal; the portal service has already checked the grant and writes its own log entry. */
    @Transactional(readOnly = true)
    public List<AgencyMessageResponse> listFor(UUID tenantId, UUID clientId, boolean openOnly) {
        return jdbc.query("SELECT " + COLS + " FROM booka_messages WHERE tenant_id = ? AND client_id = ?"
                + (openOnly ? " AND status <> 'CLOSED'" : "") + " ORDER BY taken_at DESC LIMIT " + LIST_LIMIT, MAP, tenantId, clientId);
    }

    /** Unread count for the portal badge. */
    @Transactional(readOnly = true)
    public int unreadCount(UUID tenantId, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM booka_messages WHERE tenant_id = ? AND client_id = ? AND status = 'NEW'", Integer.class, tenantId, clientId);
        return n == null ? 0 : n;
    }

    /** Marks a message read (the first reader wins; later reads change nothing). Returns the message as it now stands. */
    @Transactional
    public AgencyMessageResponse markRead(UUID tenantId, UUID clientId, UUID messageId, String readBy) {
        find(tenantId, clientId, messageId);
        jdbc.update("UPDATE booka_messages SET status = 'READ', read_at = now(), read_by = ? WHERE id = ? AND tenant_id = ? AND client_id = ? AND status = 'NEW'",
                readBy, messageId, tenantId, clientId);
        return find(tenantId, clientId, messageId);
    }

    @Transactional
    public AgencyMessageResponse close(TenantId tenantId, UUID clientId, UUID messageId, String userName) {
        AgencyMessageResponse m = find(tenantId.getValue(), clientId, messageId);
        if (!MessageRules.canClose(m.status())) throw new HandyFlowException("This message is already closed.", HttpStatus.CONFLICT, "ALREADY_CLOSED");
        jdbc.update("UPDATE booka_messages SET status = 'CLOSED', closed_at = now(), closed_by_name = ? WHERE id = ? AND tenant_id = ? AND client_id = ? AND status <> 'CLOSED'",
                userName, messageId, tenantId.getValue(), clientId);
        accessLog.did(tenantId, clientId, null, AccessLogService.MESSAGE_CLOSED, "Message from " + m.callerName());
        return find(tenantId.getValue(), clientId, messageId);
    }

    /** Sends the message to the client's contact again (staff pressed "Email again"). Does not count as a nudge. */
    @Transactional
    public AgencyMessageResponse resend(TenantId tenantId, UUID clientId, UUID messageId) {
        BookAgencyClient client = requireClient(tenantId, clientId);
        AgencyMessageResponse m = find(tenantId.getValue(), clientId, messageId);
        if (MessageRules.CLOSED.equals(m.status())) throw new HandyFlowException("This message is closed.", HttpStatus.CONFLICT, "ALREADY_CLOSED");
        if (!mailer.message(client, documents.identity(tenantId), m.callerName(), m.callerPhone(), m.callerEmail(), m.body(), MessageRules.URGENT.equals(m.urgency()), m.takenAt(), 0)) {
            throw new HandyFlowException("This client has no contact email. Add one to the client first.", HttpStatus.BAD_REQUEST, "NO_CONTACT_EMAIL");
        }
        jdbc.update("UPDATE booka_messages SET emailed_at = now() WHERE id = ?", messageId);
        return find(tenantId.getValue(), clientId, messageId);
    }

    /** Ids of unread messages that might be due a nudge (the rules decide for each). */
    @Transactional(readOnly = true)
    public List<UUID> nudgeCandidates() {
        return jdbc.queryForList("SELECT id FROM booka_messages WHERE status = 'NEW' AND nudge_count < ? ORDER BY taken_at LIMIT 500", UUID.class, MessageRules.URGENT_MAX_NUDGES);
    }

    /** Sends one nudge. The nudge is taken first with an UPDATE only one caller can win, so a rerun or a second server never repeats it. */
    @Transactional
    public boolean nudge(UUID messageId, Instant now) {
        var rows = jdbc.queryForList("SELECT tenant_id, client_id, status, urgency, nudge_count, taken_at, nudged_at FROM booka_messages WHERE id = ?", messageId);
        if (rows.isEmpty()) return false;
        var r = rows.get(0);
        UUID tenant = (UUID) r.get("tenant_id");
        UUID clientId = (UUID) r.get("client_id");
        if (!featureGuard.hasModuleFor(TenantId.of(tenant), "bookingagency")) return false;
        int sent = ((Number) r.get("nudge_count")).intValue();
        Instant takenAt = at((Timestamp) r.get("taken_at"));
        Instant last = at((Timestamp) r.get("nudged_at"));
        if (!MessageRules.nudgeDue((String) r.get("status"), (String) r.get("urgency"), sent, takenAt, last, now)) return false;
        BookAgencyClient client = clientRepo.findActiveById(tenant, clientId).orElse(null);
        if (client == null || client.getContactEmail() == null || client.getContactEmail().isBlank()) return false;
        if (jdbc.update("UPDATE booka_messages SET nudge_count = nudge_count + 1, nudged_at = ? WHERE id = ? AND status = 'NEW' AND nudge_count = ?",
                Timestamp.from(now), messageId, sent) == 0) return false;
        AgencyMessageResponse m = find(tenant, clientId, messageId);
        return mailer.message(client, documents.identity(TenantId.of(tenant)), m.callerName(), m.callerPhone(), m.callerEmail(), m.body(),
                MessageRules.URGENT.equals(m.urgency()), m.takenAt(), sent + 1);
    }

    private BookAgencyClient requireClient(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND"));
    }

    private AgencyMessageResponse find(UUID tenantId, UUID clientId, UUID id) {
        List<AgencyMessageResponse> rows = jdbc.query("SELECT " + COLS + " FROM booka_messages WHERE id = ? AND tenant_id = ? AND client_id = ?", MAP, id, tenantId, clientId);
        if (rows.isEmpty()) throw new HandyFlowException("Message not found", HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND");
        return rows.get(0);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
