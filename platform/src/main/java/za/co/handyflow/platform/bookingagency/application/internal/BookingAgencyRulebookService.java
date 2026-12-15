package za.co.handyflow.platform.bookingagency.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.dto.RulebookOverviewResponse;
import za.co.handyflow.platform.bookingagency.dto.RulebookResponse;
import za.co.handyflow.platform.bookingagency.dto.RulebookSummaryResponse;
import za.co.handyflow.platform.bookingagency.dto.SaveRulebookRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The client rulebook. Every read and write is scoped by tenant AND client. One version at a time is open (draft, sent, or sent back with
 * changes asked); one approved version is current. Each state change is a single UPDATE that names the states it may start from, so a double
 * click or two people acting at once cannot move a version twice. Approving first makes the old approved version SUPERSEDED in the same
 * transaction.
 */
@Service
@RequiredArgsConstructor
public class BookingAgencyRulebookService {

    private static final int HISTORY_LIMIT = 50;

    private final JdbcTemplate jdbc;
    private final BookAgencyClientRepository clientRepo;
    private final AgencyDocumentService documents;
    private final AgencyMailer mailer;
    private final AccessLogService accessLog;
    private final ObjectMapper json;

    private static final String COLS = "id, client_id, version, status, greeting, closing, booking_rules, faqs, contacts, created_by_name, created_at, updated_by_name, updated_at, sent_at, sent_by_name, decided_at, decided_by, decided_via, decision_note";

    private final RowMapper<RulebookResponse> map = (rs, i) -> new RulebookResponse(
            rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getInt("version"), rs.getString("status"),
            rs.getString("greeting"), rs.getString("closing"), rs.getString("booking_rules"),
            read(rs.getString("faqs"), new TypeReference<List<RulebookRules.Faq>>() {}), read(rs.getString("contacts"), new TypeReference<List<RulebookRules.Contact>>() {}),
            rs.getString("created_by_name"), at(rs.getTimestamp("created_at")), rs.getString("updated_by_name"), at(rs.getTimestamp("updated_at")),
            at(rs.getTimestamp("sent_at")), rs.getString("sent_by_name"), at(rs.getTimestamp("decided_at")), rs.getString("decided_by"),
            rs.getString("decided_via"), rs.getString("decision_note"), null);

    private static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }

    private <T> List<T> read(String s, TypeReference<List<T>> type) {
        try { return s == null ? List.of() : json.readValue(s, type); }
        catch (JsonProcessingException e) { throw new IllegalStateException("The stored rulebook could not be read", e); }
    }

    private String write(Object o) {
        try { return json.writeValueAsString(o); }
        catch (JsonProcessingException e) { throw new IllegalStateException("The rulebook could not be written", e); }
    }

    /** Staff view: the approved version, the open one, and the history. */
    @Transactional(readOnly = true)
    public RulebookOverviewResponse overview(TenantId tenantId, UUID clientId) {
        requireClient(tenantId.getValue(), clientId);
        accessLog.viewed(tenantId, clientId, AccessLogService.RULEBOOK_VIEW, "Rulebook");
        return new RulebookOverviewResponse(byStatus(tenantId.getValue(), clientId, RulebookRules.APPROVED), open(tenantId.getValue(), clientId), history(tenantId.getValue(), clientId));
    }

    /** Portal view: the approved version, and the version waiting for the client to decide. Drafts are never shown. The caller has checked the grant. */
    @Transactional(readOnly = true)
    public RulebookOverviewResponse portalView(UUID tenantId, UUID clientId) {
        RulebookResponse open = open(tenantId, clientId);
        return new RulebookOverviewResponse(byStatus(tenantId, clientId, RulebookRules.APPROVED),
                open != null && RulebookRules.SENT.equals(open.status()) ? open : null, List.of());
    }

    /** Saves the open version, or starts a new one (a copy of the approved version when there is one) when none is open. */
    @Transactional
    public RulebookResponse save(TenantId tenantId, UUID clientId, SaveRulebookRequest req, String userName) {
        requireClient(tenantId.getValue(), clientId);
        RulebookRules.Content c = RulebookRules.clean(new RulebookRules.Content(req.greeting(), req.closing(), req.bookingRules(), req.faqs(), req.contacts()));
        String problem = RulebookRules.problem(c);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_RULEBOOK");
        RulebookResponse open = open(tenantId.getValue(), clientId);
        try {
            if (open != null) {
                if (!RulebookRules.canEdit(open.status())) {
                    throw new HandyFlowException("This version is waiting for the client. Withdraw it before changing it.", HttpStatus.CONFLICT, "RULEBOOK_SENT");
                }
                int n = jdbc.update("UPDATE booka_rulebooks SET greeting = ?, closing = ?, booking_rules = ?, faqs = ?::jsonb, contacts = ?::jsonb, updated_by_name = ?, updated_at = now() "
                                + "WHERE id = ? AND tenant_id = ? AND client_id = ? AND status IN ('DRAFT','CHANGES_ASKED')",
                        c.greeting(), c.closing(), c.bookingRules(), write(c.faqs()), write(c.contacts()), userName, open.id(), tenantId.getValue(), clientId);
                if (n != 1) throw new HandyFlowException("This version changed while you were editing. Reload and try again.", HttpStatus.CONFLICT, "RULEBOOK_CHANGED");
                return find(tenantId.getValue(), clientId, open.id());
            }
            UUID id = UUID.randomUUID();
            jdbc.update("INSERT INTO booka_rulebooks (id, tenant_id, client_id, version, status, greeting, closing, booking_rules, faqs, contacts, created_by_name, updated_by_name) "
                            + "VALUES (?,?,?, (SELECT COALESCE(MAX(version),0)+1 FROM booka_rulebooks WHERE client_id = ?), 'DRAFT', ?,?,?, ?::jsonb, ?::jsonb, ?, ?)",
                    id, tenantId.getValue(), clientId, clientId, c.greeting(), c.closing(), c.bookingRules(), write(c.faqs()), write(c.contacts()), userName, userName);
            return find(tenantId.getValue(), clientId, id);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("Someone else just started a new version. Reload and try again.", HttpStatus.CONFLICT, "RULEBOOK_CHANGED");
        }
    }

    /** Asks the client to approve the open version and emails their contact. A client with no contact email still sees it in the portal. */
    @Transactional
    public RulebookResponse send(TenantId tenantId, UUID clientId, String userName) {
        BookAgencyClient client = requireClient(tenantId.getValue(), clientId);
        RulebookResponse open = requireOpen(tenantId.getValue(), clientId);
        if (!RulebookRules.canSend(open.status())) throw new HandyFlowException("This version has already been sent to the client.", HttpStatus.CONFLICT, "RULEBOOK_SENT");
        String problem = RulebookRules.sendProblem(RulebookRules.clean(contentOf(open)));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_RULEBOOK");
        int n = jdbc.update("UPDATE booka_rulebooks SET status = 'SENT', sent_at = now(), sent_by_name = ?, decided_at = NULL, decided_by = NULL, decided_via = NULL, decision_note = NULL, updated_at = now() "
                + "WHERE id = ? AND tenant_id = ? AND client_id = ? AND status IN ('DRAFT','CHANGES_ASKED')", userName, open.id(), tenantId.getValue(), clientId);
        if (n != 1) throw new HandyFlowException("This version changed. Reload and try again.", HttpStatus.CONFLICT, "RULEBOOK_CHANGED");
        boolean emailed = mailer.rulebookRequest(client, documents.identity(tenantId), open.version());
        accessLog.did(tenantId, clientId, null, AccessLogService.RULEBOOK_SENT, "Rulebook version " + open.version() + " sent for approval");
        return find(tenantId.getValue(), clientId, open.id()).withEmailed(emailed);
    }

    /** Takes a sent version back to a draft (for example to fix a mistake before the client has answered). */
    @Transactional
    public RulebookResponse withdraw(TenantId tenantId, UUID clientId) {
        requireClient(tenantId.getValue(), clientId);
        RulebookResponse open = requireOpen(tenantId.getValue(), clientId);
        int n = jdbc.update("UPDATE booka_rulebooks SET status = 'DRAFT', updated_at = now() WHERE id = ? AND tenant_id = ? AND client_id = ? AND status = 'SENT'",
                open.id(), tenantId.getValue(), clientId);
        if (n != 1) throw new HandyFlowException("Only a version waiting for the client can be withdrawn.", HttpStatus.CONFLICT, "RULEBOOK_NOT_SENT");
        return find(tenantId.getValue(), clientId, open.id());
    }

    /** Staff record that the client agreed outside the portal (a call, a meeting). The note says how. */
    @Transactional
    public RulebookResponse agree(TenantId tenantId, UUID clientId, String note, String userName) {
        requireClient(tenantId.getValue(), clientId);
        String noteProblem = RulebookRules.noteProblem(note, "Say how the client agreed, for example \"Agreed by phone with Thandi on 14 December\".");
        if (noteProblem != null) throw new HandyFlowException(noteProblem, HttpStatus.BAD_REQUEST, "BAD_NOTE");
        RulebookResponse open = requireOpen(tenantId.getValue(), clientId);
        String problem = RulebookRules.sendProblem(RulebookRules.clean(contentOf(open)));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_RULEBOOK");
        approve(tenantId.getValue(), clientId, open.id(), userName, "STAFF", note.trim(), "'DRAFT','SENT','CHANGES_ASKED'");
        accessLog.did(tenantId, clientId, null, AccessLogService.RULEBOOK_AGREED, "Rulebook version " + open.version() + " agreed with the client: " + note.trim());
        return find(tenantId.getValue(), clientId, open.id());
    }

    /** The client approves the version they were sent. The portal service has checked the grant and writes the access log. */
    @Transactional
    public RulebookResponse approveByClient(UUID tenantId, UUID clientId, UUID versionId, String byEmail) {
        BookAgencyClient client = requireClient(tenantId, clientId);
        RulebookResponse v = find(tenantId, clientId, versionId);
        if (!RulebookRules.canDecide(v.status())) throw new HandyFlowException("This version is not waiting for your decision.", HttpStatus.CONFLICT, "RULEBOOK_NOT_SENT");
        approve(tenantId, clientId, versionId, byEmail, "PORTAL", null, "'SENT'");
        mailer.rulebookDecision(client, documents.identity(TenantId.of(tenantId)), v.version(), true, byEmail, null);
        return find(tenantId, clientId, versionId);
    }

    /** The client sends the version back and says what to change. */
    @Transactional
    public RulebookResponse askChangesByClient(UUID tenantId, UUID clientId, UUID versionId, String byEmail, String comment) {
        BookAgencyClient client = requireClient(tenantId, clientId);
        String problem = RulebookRules.noteProblem(comment, "Tell us what you would like changed.");
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_NOTE");
        RulebookResponse v = find(tenantId, clientId, versionId);
        int n = jdbc.update("UPDATE booka_rulebooks SET status = 'CHANGES_ASKED', decided_at = now(), decided_by = ?, decided_via = 'PORTAL', decision_note = ?, updated_at = now() "
                + "WHERE id = ? AND tenant_id = ? AND client_id = ? AND status = 'SENT'", byEmail, comment.trim(), versionId, tenantId, clientId);
        if (n != 1) throw new HandyFlowException("This version is not waiting for your decision.", HttpStatus.CONFLICT, "RULEBOOK_NOT_SENT");
        mailer.rulebookDecision(client, documents.identity(TenantId.of(tenantId)), v.version(), false, byEmail, comment.trim());
        return find(tenantId, clientId, versionId);
    }

    /** Makes a version the approved one. The old approved version is superseded first; if the version is no longer in a state that may be approved the whole move is undone. */
    private void approve(UUID tenantId, UUID clientId, UUID versionId, String by, String via, String note, String fromStates) {
        jdbc.update("UPDATE booka_rulebooks SET status = 'SUPERSEDED', updated_at = now() WHERE tenant_id = ? AND client_id = ? AND status = 'APPROVED'", tenantId, clientId);
        int n = jdbc.update("UPDATE booka_rulebooks SET status = 'APPROVED', decided_at = now(), decided_by = ?, decided_via = ?, decision_note = ?, updated_at = now() "
                + "WHERE id = ? AND tenant_id = ? AND client_id = ? AND status IN (" + fromStates + ")", by, via, note, versionId, tenantId, clientId);
        if (n != 1) throw new HandyFlowException("This version changed. Reload and try again.", HttpStatus.CONFLICT, "RULEBOOK_CHANGED");
    }

    private static RulebookRules.Content contentOf(RulebookResponse r) {
        return new RulebookRules.Content(r.greeting(), r.closing(), r.bookingRules(), r.faqs(), r.contacts());
    }

    private RulebookResponse requireOpen(UUID tenantId, UUID clientId) {
        RulebookResponse open = open(tenantId, clientId);
        if (open == null) throw new HandyFlowException("There is no version being worked on. Save a draft first.", HttpStatus.CONFLICT, "NO_OPEN_RULEBOOK");
        return open;
    }

    private RulebookResponse open(UUID tenantId, UUID clientId) {
        List<RulebookResponse> l = jdbc.query("SELECT " + COLS + " FROM booka_rulebooks WHERE tenant_id = ? AND client_id = ? AND status IN ('DRAFT','SENT','CHANGES_ASKED') LIMIT 1", map, tenantId, clientId);
        return l.isEmpty() ? null : l.get(0);
    }

    private RulebookResponse byStatus(UUID tenantId, UUID clientId, String status) {
        List<RulebookResponse> l = jdbc.query("SELECT " + COLS + " FROM booka_rulebooks WHERE tenant_id = ? AND client_id = ? AND status = ? LIMIT 1", map, tenantId, clientId, status);
        return l.isEmpty() ? null : l.get(0);
    }

    private List<RulebookSummaryResponse> history(UUID tenantId, UUID clientId) {
        return jdbc.query("SELECT id, version, status, updated_at, decided_at, decided_by, decided_via FROM booka_rulebooks WHERE tenant_id = ? AND client_id = ? ORDER BY version DESC LIMIT " + HISTORY_LIMIT,
                (rs, i) -> new RulebookSummaryResponse(rs.getObject("id", UUID.class), rs.getInt("version"), rs.getString("status"), at(rs.getTimestamp("updated_at")),
                        at(rs.getTimestamp("decided_at")), rs.getString("decided_by"), rs.getString("decided_via")), tenantId, clientId);
    }

    private RulebookResponse find(UUID tenantId, UUID clientId, UUID id) {
        List<RulebookResponse> l = jdbc.query("SELECT " + COLS + " FROM booka_rulebooks WHERE id = ? AND tenant_id = ? AND client_id = ?", map, id, tenantId, clientId);
        if (l.isEmpty()) throw new HandyFlowException("Rulebook version not found", HttpStatus.NOT_FOUND, "RULEBOOK_NOT_FOUND");
        return l.get(0);
    }

    private BookAgencyClient requireClient(UUID tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND"));
    }
}
