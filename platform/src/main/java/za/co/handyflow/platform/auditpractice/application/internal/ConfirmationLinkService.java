package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The firm's side of the confirmation network: make a one-time link, see what came back, accept or set aside an answer. */
@Service("auditPracticeConfirmationLinkService")
@RequiredArgsConstructor
public class ConfirmationLinkService {

    public record LinkRow(UUID id, UUID confirmationId, String status, boolean showAmount, Instant expiresAt, Instant createdAt, Instant answeredAt, String emailedTo, Instant emailedAt) {}
    public record ResponseRow(UUID id, UUID confirmationId, boolean agrees, BigDecimal amount, String responderName, String responderRole, String comment, Instant receivedAt,
                              String reviewStatus, String reviewNote) {}
    public record Overview(List<LinkRow> links, List<ResponseRow> responses) {}
    public record CreateBody(Integer days, Boolean showAmount, String email) {}
    public record Created(LinkRow link, String url, boolean emailQueued) {}
    public record ReviewBody(String action, String note) {}

    private final JdbcTemplate jdbc;
    private final ConfirmationService confirmations;
    private final EmailService emailService;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        List<LinkRow> links = jdbc.query("SELECT l.id, l.confirmation_id, l.status, l.show_amount, l.expires_at, l.created_at, l.answered_at, l.emailed_to, l.emailed_at FROM ap_confirmation_links l JOIN ap_confirmations c ON c.id = l.confirmation_id AND c.tenant_id = l.tenant_id WHERE l.tenant_id = ? AND c.engagement_id = ? ORDER BY l.created_at DESC",
                (rs, i) -> new LinkRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getTimestamp(5).toInstant(), rs.getTimestamp(6).toInstant(), rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant(), rs.getString(8), rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant()),
                t.getValue(), engagementId);
        List<ResponseRow> responses = jdbc.query("SELECT r.id, r.confirmation_id, r.agrees, r.amount, r.responder_name, r.responder_role, r.comment, r.received_at, r.review_status, r.review_note FROM ap_confirmation_responses r JOIN ap_confirmations c ON c.id = r.confirmation_id AND c.tenant_id = r.tenant_id WHERE r.tenant_id = ? AND c.engagement_id = ? ORDER BY r.received_at DESC",
                (rs, i) -> new ResponseRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3), rs.getBigDecimal(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getString(9), rs.getString(10)),
                t.getValue(), engagementId);
        return new Overview(links, responses);
    }

    @Transactional
    public Created create(TenantId t, UUID engagementId, UUID confirmationId, CreateBody b, UUID by) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        List<Object[]> c = jdbc.query("SELECT status, book_amount FROM ap_confirmations WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getBigDecimal(2)}, t.getValue(), engagementId, confirmationId);
        if (c.isEmpty()) throw new ResourceNotFoundException("Confirmation", confirmationId.toString());
        Integer live = jdbc.queryForObject("SELECT count(*) FROM ap_confirmation_links WHERE tenant_id = ? AND confirmation_id = ? AND status = 'ACTIVE' AND expires_at > now()", Integer.class, t.getValue(), confirmationId);
        // An expired link still counts as live in the table until it is revoked, so retire it here rather than make the firm do it.
        jdbc.update("UPDATE ap_confirmation_links SET status = 'REVOKED', revoked_at = now() WHERE tenant_id = ? AND confirmation_id = ? AND status = 'ACTIVE' AND expires_at <= now()", t.getValue(), confirmationId);
        boolean show = Boolean.TRUE.equals(b == null ? null : b.showAmount());
        Integer days = b == null ? null : b.days();
        bad(ConfirmationLinkRules.emailProblem(b == null ? null : b.email()));
        bad(ConfirmationLinkRules.createProblem((String) c.get(0)[0], live != null && live > 0, days, show, (BigDecimal) c.get(0)[1]));
        String token = ConfirmationLinkRules.newToken();
        Instant expires = ConfirmationLinkRules.expiry(Instant.now(), days);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_confirmation_links (id, tenant_id, confirmation_id, token_hash, show_amount, expires_at, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, t.getValue(), confirmationId, ConfirmationLinkRules.hash(token), show, java.sql.Timestamp.from(expires), by);
        String base = frontendUrl == null ? "" : frontendUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String url = base + "/confirm/" + token;
        String email = b == null || b.email() == null || b.email().isBlank() ? null : b.email().trim();
        boolean queued = false;
        if (email != null) {
            List<String[]> who = jdbc.query("SELECT f.name, cl.name, c.party_name, c.account_ref FROM ap_confirmations c JOIN ap_engagements e ON e.id = c.engagement_id AND e.tenant_id = c.tenant_id JOIN ap_clients cl ON cl.id = e.client_id AND cl.tenant_id = e.tenant_id LEFT JOIN ap_firms f ON f.tenant_id = c.tenant_id WHERE c.tenant_id = ? AND c.id = ?",
                    (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, t.getValue(), confirmationId);
            String[] w = who.isEmpty() ? new String[]{null, "", "", null} : who.get(0);
            emailService.send(email, ConfirmationLinkRules.emailSubject(w[0]), ConfirmationLinkRules.emailHtml(w[0], w[1], w[2], w[3], url, java.time.LocalDate.ofInstant(expires, java.time.ZoneOffset.UTC)));
            jdbc.update("UPDATE ap_confirmation_links SET emailed_to = ?, emailed_at = now() WHERE tenant_id = ? AND id = ?", email, t.getValue(), id);
            queued = true;
        }
        return new Created(new LinkRow(id, confirmationId, "ACTIVE", show, expires, Instant.now(), null, email, queued ? Instant.now() : null), url, queued);
    }

    @Transactional
    public Overview revoke(TenantId t, UUID engagementId, UUID confirmationId, UUID linkId) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        int n = jdbc.update("UPDATE ap_confirmation_links SET status = 'REVOKED', revoked_at = now() WHERE tenant_id = ? AND id = ? AND confirmation_id = ? AND status = 'ACTIVE' AND confirmation_id IN (SELECT id FROM ap_confirmations WHERE tenant_id = ? AND engagement_id = ?)",
                t.getValue(), linkId, confirmationId, t.getValue(), engagementId);
        if (n == 0) throw new HandyFlowException("That link is not live", HttpStatus.BAD_REQUEST, "INVALID");
        return overview(t, engagementId);
    }

    /** Accepting puts the answer into the register as a reply received directly from the other party; setting aside keeps it on file with the reason. */
    @Transactional
    public Overview review(TenantId t, UUID engagementId, UUID confirmationId, UUID responseId, ReviewBody b, UUID by) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        String action = b == null ? null : b.action();
        if (!"accept".equals(action) && !"dismiss".equals(action)) throw new HandyFlowException("Choose accept or set aside", HttpStatus.BAD_REQUEST, "INVALID");
        List<Object[]> r = jdbc.query("SELECT r.review_status, r.agrees, r.amount, r.comment, r.received_at, l.show_amount, c.book_amount FROM ap_confirmation_responses r JOIN ap_confirmation_links l ON l.id = r.link_id AND l.tenant_id = r.tenant_id JOIN ap_confirmations c ON c.id = r.confirmation_id AND c.tenant_id = r.tenant_id WHERE r.tenant_id = ? AND r.id = ? AND r.confirmation_id = ? AND c.engagement_id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getBoolean(2), rs.getBigDecimal(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getBoolean(6), rs.getBigDecimal(7)},
                t.getValue(), responseId, confirmationId, engagementId);
        if (r.isEmpty()) throw new ResourceNotFoundException("Confirmation answer", responseId.toString());
        Object[] x = r.get(0);
        bad(ConfirmationLinkRules.reviewProblem((String) x[0], action, b.note()));
        if ("accept".equals(action)) {
            boolean agrees = (Boolean) x[1];
            BigDecimal amount = ConfirmationLinkRules.amountToRecord(agrees, (Boolean) x[5], (BigDecimal) x[6], (BigDecimal) x[2]);
            String explanation = b.note() != null && !b.note().isBlank() ? b.note() : (String) x[3];
            LocalDate received = BusinessTime.today(BusinessTime.DEFAULT_ZONE, (Instant) x[4]);
            confirmations.reply(t, engagementId, confirmationId, new ConfirmationService.ReplyBody(received, amount, Boolean.TRUE, explanation));
        }
        jdbc.update("UPDATE ap_confirmation_responses SET review_status = ?, reviewed_by = ?, reviewed_at = now(), review_note = ? WHERE tenant_id = ? AND id = ?",
                "accept".equals(action) ? "ACCEPTED" : "DISMISSED", by, b.note() == null || b.note().isBlank() ? null : b.note().trim(), t.getValue(), responseId);
        return overview(t, engagementId);
    }

    private String engagementStatus(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
