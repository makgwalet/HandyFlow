package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerService.StatementRow;
import za.co.handyflow.platform.property.domain.model.OwnerPortalRules;
import za.co.handyflow.platform.property.dto.PortalAuthResponse;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * The owner portal (PR-21): a landlord reads their own statements, arrears and signed leases. View and download only.
 * Access is decided only by a live grant on the owner record. Invite links are random, stored as a hash, and last 7 days.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyOwnerPortalService {

    public record OwnerRef(UUID ownerId, String name, String agency) {}
    public record GrantRow(UUID id, String email, String status, OffsetDateTime invitedAt, OffsetDateTime acceptedAt) {}
    public record PropRow(String name, int units, int occupied) {}
    public record ArrearsRow(String property, String unit, String lessee, BigDecimal owing) {}
    public record Summary(UUID ownerId, String name, String agency, List<PropRow> properties, BigDecimal arrearsTotal, List<ArrearsRow> arrears, BigDecimal reserveHeld) {}
    public record LeaseDocRow(UUID leaseId, String property, String unit, String lessee, int version, OffsetDateTime executedAt) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final PropertyOwnerService owners;
    private final PropertyDocumentService documents;
    private final PropertyLeaseSigningService signing;
    private final EmailService email;
    private final PropertyMailer mailer;
    private final PortalUserRepository portalUsers;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService jwt;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    // ── Staff: invite, list, revoke ─────────────────────────────────────────

    @Transactional
    public GrantRow invite(TenantId t, UUID ownerId, String toEmail, UUID by) {
        List<String> found = jdbc.queryForList("SELECT email FROM property_owners WHERE id = ? AND tenant_id = ?", String.class, ownerId, t.getValue());
        if (found.isEmpty()) throw new ResourceNotFoundException("Owner", ownerId.toString());
        String to = clean(toEmail) != null ? clean(toEmail) : found.get(0);
        if (to == null || !to.contains("@")) throw new HandyFlowException("Give an email address for the owner.", HttpStatus.BAD_REQUEST, "EMAIL");
        to = to.toLowerCase();
        Integer open = jdbc.queryForObject("SELECT count(*) FROM prop_owner_portal_grants WHERE owner_id = ? AND lower(invite_email) = ? AND status <> 'REVOKED'", Integer.class, ownerId, to);
        if (open != null && open > 0) throw new HandyFlowException("This email already has an invite or access for this owner. Revoke it first to send a new one.", HttpStatus.CONFLICT, "ALREADY_INVITED");
        String token = newToken();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO prop_owner_portal_grants (id, tenant_id, owner_id, invite_email, token_hash, token_expires_at, invited_by) VALUES (?, ?, ?, ?, ?, now() + interval '7 days', ?)",
                id, t.getValue(), ownerId, to, hash(token), by);
        sendInvite(t, to, token);
        return grants(t, ownerId).stream().filter(g -> g.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<GrantRow> grants(TenantId t, UUID ownerId) {
        return jdbc.query("SELECT id, invite_email, status, invited_at, accepted_at FROM prop_owner_portal_grants WHERE owner_id = ? AND tenant_id = ? ORDER BY invited_at DESC",
                (rs, i) -> new GrantRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, OffsetDateTime.class), rs.getObject(5, OffsetDateTime.class)), ownerId, t.getValue());
    }

    @Transactional
    public void revoke(TenantId t, UUID ownerId, UUID grantId, UUID by) {
        int n = jdbc.update("UPDATE prop_owner_portal_grants SET status = 'REVOKED', token_hash = NULL, revoked_by = ?, revoked_at = now() WHERE id = ? AND owner_id = ? AND tenant_id = ? AND status <> 'REVOKED'",
                by, grantId, ownerId, t.getValue());
        if (n == 0) throw new ResourceNotFoundException("Portal access", grantId.toString());
    }

    private void sendInvite(TenantId t, String to, String token) {
        try {
            String landlord = mailer.fromName(t);
            String link = frontendUrl + "/property-owner/accept?token=" + token;
            String subject = "Your owner portal invitation from " + landlord;
            String html = PropertyEmailText.digest(landlord, LocalDate.now().toString(), List.of(new PropertyEmailText.DigestSection(subject, List.of(
                    "You can now see your monthly statements, rent owing and signed leases online.",
                    "Open this link to set up your account (it works for 7 days): " + link))));
            email.send(to, subject, html);
        } catch (Exception e) {
            log.error("[Property] Owner portal invite email to {} failed: {}", to, e.getMessage(), e);
        }
    }

    // ── Owner: sign up and sign in ──────────────────────────────────────────

    /** A new person sets a password. Someone who already has a portal login gives that password (PortalAccounts.forInvite); tries are limited per address. */
    @Transactional
    public PortalAuthResponse registerViaInvite(String token, String password, String fullName) {
        Object[] g = pendingGrant(token);
        String mail = (String) g[1];
        // The password rule is for a new login. Someone who already has one proves it instead, however long its password is.
        if (portalUsers.findByEmail(mail).isEmpty()) {
            String weak = OwnerPortalRules.passwordProblem(password);
            if (weak != null) throw new HandyFlowException(weak, HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
        }
        PortalUser user = PortalAccounts.forInvite(portalUsers, passwordEncoder, mail, password, fullName);
        jdbc.update("UPDATE prop_owner_portal_grants SET status = 'ACTIVE', portal_user_id = ?, accepted_at = now(), token_hash = NULL WHERE id = ?", user.getId(), g[0]);
        return new PortalAuthResponse(jwt.generateToken(user.getId(), user.getEmail()), user.getId(), user.getEmail(), user.getFullName());
    }

    /** A signed-in portal user accepts an invite sent to their own email address. */
    @Transactional
    public void acceptExisting(UUID portalUserId, String token) {
        Object[] g = pendingGrant(token);
        PortalUser u = portalUsers.findById(portalUserId).orElseThrow(() -> new HandyFlowException("Please sign in again.", HttpStatus.UNAUTHORIZED, "SIGN_IN"));
        if (!u.getEmail().equalsIgnoreCase((String) g[1]))
            throw new HandyFlowException("This invitation was sent to a different email address.", HttpStatus.FORBIDDEN, "WRONG_EMAIL");
        jdbc.update("UPDATE prop_owner_portal_grants SET status = 'ACTIVE', portal_user_id = ?, accepted_at = now(), token_hash = NULL WHERE id = ?", portalUserId, g[0]);
    }

    private Object[] pendingGrant(String token) {
        if (token == null || token.isBlank()) throw new HandyFlowException("This invite link is invalid.", HttpStatus.BAD_REQUEST, "INVALID_INVITE");
        List<Object[]> r = jdbc.query("SELECT id, invite_email, tenant_id FROM prop_owner_portal_grants WHERE token_hash = ? AND status = 'PENDING' AND token_expires_at > now()",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)}, hash(token.trim()));
        if (r.isEmpty()) throw new HandyFlowException("This invite link has expired or has already been used.", HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        TenantSession.enter((UUID) r.get(0)[2]);
        return r.get(0);
    }

    // ── Owner: reading ──────────────────────────────────────────────────────

    private TenantId access(UUID portalUser, UUID ownerId) {
        List<UUID> t = jdbc.queryForList("SELECT tenant_id FROM prop_owner_portal_grants WHERE portal_user_id = ? AND owner_id = ? AND status = 'ACTIVE'", UUID.class, portalUser, ownerId);
        if (t.isEmpty()) throw new HandyFlowException("You don't have access to this owner.", HttpStatus.FORBIDDEN, "NO_ACCESS");
        TenantSession.enter(t.get(0));
        return TenantId.of(t.get(0));
    }

    @Transactional(readOnly = true)
    public List<OwnerRef> mine(UUID portalUser) {
        return jdbc.query("""
                SELECT o.id, o.name, COALESCE(tn.name, '') FROM prop_owner_portal_grants g JOIN property_owners o ON o.id = g.owner_id
                  LEFT JOIN tenants tn ON tn.id = g.tenant_id WHERE g.portal_user_id = ? AND g.status = 'ACTIVE' ORDER BY o.name""",
                (rs, i) -> new OwnerRef(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), portalUser);
    }

    @Transactional(readOnly = true)
    public Summary summary(UUID portalUser, UUID ownerId) {
        TenantId t = access(portalUser, ownerId);
        OwnerRef ref = mine(portalUser).stream().filter(o -> o.ownerId().equals(ownerId)).findFirst().orElseThrow();
        List<PropRow> props = jdbc.query("""
                SELECT p.name, count(u.id), count(u.id) FILTER (WHERE u.status = 'OCCUPIED') FROM properties p
                  LEFT JOIN property_units u ON u.property_id = p.id AND u.deleted_at IS NULL
                 WHERE p.owner_id = ? AND p.tenant_id = ? AND p.deleted_at IS NULL GROUP BY p.id, p.name ORDER BY p.name""",
                (rs, i) -> new PropRow(rs.getString(1), rs.getInt(2), rs.getInt(3)), ownerId, t.getValue());
        List<ArrearsRow> arrears = jdbc.query("""
                SELECT p.name, u.unit_number, l.lessee_name,
                       SUM(c.amount - COALESCE((SELECT SUM(x.amount) FROM lease_allocations x WHERE x.charge_id = c.id AND x.reversed = FALSE), 0)) AS owing
                  FROM lease_transactions c JOIN leases l ON l.id = c.lease_id JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE p.owner_id = ? AND c.tenant_id = ? AND c.tx_type = 'CHARGE' AND c.reversed = FALSE AND c.charge_type <> 'DEPOSIT' AND c.due_date < CURRENT_DATE
                   AND l.deleted_at IS NULL AND l.status = 'ACTIVE'
                 GROUP BY p.name, u.unit_number, l.lessee_name
                HAVING SUM(c.amount - COALESCE((SELECT SUM(x.amount) FROM lease_allocations x WHERE x.charge_id = c.id AND x.reversed = FALSE), 0)) > 0
                 ORDER BY p.name, u.unit_number""",
                (rs, i) -> new ArrearsRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), ownerId, t.getValue());
        BigDecimal total = arrears.stream().map(ArrearsRow::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal reserve = jdbc.query("SELECT reserve_held FROM property_owner_statements WHERE owner_id = ? AND status <> 'DRAFT' ORDER BY period_year DESC, period_month DESC LIMIT 1",
                rs -> rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO, ownerId);
        return new Summary(ownerId, ref.name(), ref.agency(), props, total, arrears, reserve);
    }

    /** Issued and paid statements only. A draft is the agency's working copy. */
    @Transactional(readOnly = true)
    public List<StatementRow> statements(UUID portalUser, UUID ownerId) {
        TenantId t = access(portalUser, ownerId);
        return owners.statements(t, ownerId, null).stream().filter(s -> !"DRAFT".equals(s.status())).toList();
    }

    public byte[] statementPdf(UUID portalUser, UUID ownerId, UUID statementId) {
        TenantId t = access(portalUser, ownerId);
        boolean mine = owners.statements(t, ownerId, null).stream().anyMatch(s -> s.id().equals(statementId) && !"DRAFT".equals(s.status()));
        if (!mine) throw new ResourceNotFoundException("Statement", statementId.toString());
        return documents.ownerStatementPdf(t, statementId);
    }

    @Transactional(readOnly = true)
    public List<LeaseDocRow> signedLeases(UUID portalUser, UUID ownerId) {
        TenantId t = access(portalUser, ownerId);
        return jdbc.query("""
                SELECT l.id, p.name, u.unit_number, l.lessee_name, d.version, d.executed_at
                  FROM lease_documents d JOIN leases l ON l.id = d.lease_id JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE p.owner_id = ? AND d.tenant_id = ? AND d.status = 'EXECUTED' ORDER BY d.executed_at DESC""",
                (rs, i) -> new LeaseDocRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getObject(6, OffsetDateTime.class)), ownerId, t.getValue());
    }

    public byte[] signedLeasePdf(UUID portalUser, UUID ownerId, UUID leaseId) {
        TenantId t = access(portalUser, ownerId);
        boolean mine = signedLeases(portalUser, ownerId).stream().anyMatch(d -> d.leaseId().equals(leaseId));
        if (!mine) throw new ResourceNotFoundException("Lease", leaseId.toString());
        return signing.executedPdf(t, leaseId, null);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static String newToken() { byte[] b = new byte[32]; RANDOM.nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    private static String hash(String s) { return OwnerPortalRules.tokenHash(s); }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
