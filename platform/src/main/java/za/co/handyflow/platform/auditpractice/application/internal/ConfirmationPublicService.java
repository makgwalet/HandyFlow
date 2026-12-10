package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The page behind a confirmation link. No login: the secret in the link is the credential, so it is looked up by its hash across
 * tenants (deliberately outside the firm-scope scan, like the business-side services). Opening the page changes nothing.
 * Every failure gives the same message so a guesser learns nothing.
 */
@Service("auditPracticeConfirmationPublicService")
@RequiredArgsConstructor
public class ConfirmationPublicService {

    public record View(String firmName, String clientName, String type, String partyName, String accountRef, String currency, BigDecimal amount, boolean amountShown) {}
    public record AnswerBody(Boolean agrees, BigDecimal amount, String name, String role, String comment) {}

    private static final String CLOSED = "This link is no longer open";

    private final JdbcTemplate jdbc;

    private record Found(UUID linkId, UUID tenant, UUID confirmationId, boolean showAmount, View view) {}

    @Transactional(readOnly = true)
    public View view(String token) { return find(token).view(); }

    @Transactional
    public View answer(String token, AnswerBody b) {
        Found f = find(token);
        String problem = ConfirmationLinkRules.answerProblem(b == null ? null : b.agrees(), b == null ? null : b.amount(), f.showAmount(), b == null ? null : b.name(), b == null ? null : b.role(), b == null ? null : b.comment());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
        // One answer per link: the claim on the link row decides, so two submissions at once cannot both succeed.
        int claimed = jdbc.update("UPDATE ap_confirmation_links SET status = 'ANSWERED', answered_at = now() WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", f.linkId(), f.tenant());
        if (claimed == 0) throw closed();
        jdbc.update("INSERT INTO ap_confirmation_responses (tenant_id, confirmation_id, link_id, agrees, amount, responder_name, responder_role, comment) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                f.tenant(), f.confirmationId(), f.linkId(), b.agrees(), b.amount(), b.name().trim(), blank(b.role()), blank(b.comment()));
        return f.view();
    }

    private Found find(String token) {
        if (!ConfirmationLinkRules.looksLikeToken(token)) throw closed();
        List<Object[]> r = jdbc.query("SELECT l.id, l.tenant_id, l.confirmation_id, l.show_amount, l.status, l.expires_at, c.status, c.conf_type, c.party_name, c.account_ref, c.currency, c.book_amount, f.name, cl.name "
                        + "FROM ap_confirmation_links l JOIN ap_confirmations c ON c.id = l.confirmation_id AND c.tenant_id = l.tenant_id JOIN ap_engagements e ON e.id = c.engagement_id AND e.tenant_id = c.tenant_id "
                        + "JOIN ap_clients cl ON cl.id = e.client_id AND cl.tenant_id = e.tenant_id LEFT JOIN ap_firms f ON f.tenant_id = l.tenant_id WHERE l.token_hash = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBoolean(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8),
                        rs.getString(9), rs.getString(10), rs.getString(11), rs.getBigDecimal(12), rs.getString(13), rs.getString(14)},
                ConfirmationLinkRules.hash(token));
        if (r.isEmpty()) throw closed();
        Object[] x = r.get(0);
        if (ConfirmationLinkRules.openProblem((String) x[4], (Instant) x[5], Instant.now(), (String) x[6]) != null) throw closed();
        boolean show = (Boolean) x[3];
        View v = new View((String) x[12], (String) x[13], (String) x[7], (String) x[8], (String) x[9], (String) x[10], show ? (BigDecimal) x[11] : null, show);
        return new Found((UUID) x[0], (UUID) x[1], (UUID) x[2], show, v);
    }

    private static HandyFlowException closed() { return new HandyFlowException(CLOSED, HttpStatus.NOT_FOUND, "NOT_FOUND"); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
