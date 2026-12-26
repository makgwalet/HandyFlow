package za.co.handyflow.platform.identity.accounts;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One person, one sign-in, over all the companies they work for (V1528). The ID of a user is a membership; the account is the person behind it.
 * <p>
 * Everything here starts from the caller's own membership, never from an account ID or a company in a request, and answers only with companies whose address the
 * caller has confirmed. That is why these queries may cross companies.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Accounts {

    /** LINKED: one password, and switching without it. OFFERED: the same confirmed address, but nobody has linked it yet. */
    public enum Link { LINKED, OFFERED }

    /** @param membershipId the user ID in that company @param open false when the company or the membership is not active */
    public record Company(UUID membershipId, UUID tenantId, String name, String slug, Link link, boolean current, boolean open) {}

    public record Membership(UUID userId, UUID tenantId) {}

    private record Me(UUID accountId, String email, boolean verified, String passwordHash) {}

    private final JdbcTemplate jdbc;

    /** The companies of the person behind a membership, this one first. */
    @Transactional(readOnly = true)
    public List<Company> companies(UUID userId) {
        Me me = me(userId);
        return jdbc.query("""
                SELECT u.id, t.id, t.name, t.slug, (u.id = ? OR u.account_id = ?) AS linked, u.id = ? AS current, (u.status = 'ACTIVE' AND t.status IN ('TRIAL', 'ACTIVE')) AS open
                  FROM users u JOIN tenants t ON t.id = u.tenant_id
                 WHERE u.id = ? OR u.account_id = ? OR (? AND u.email_verified AND u.account_id IS NULL AND lower(btrim(u.email)) = ?)
                 ORDER BY current DESC, linked DESC, lower(t.name), t.id""",
                (rs, i) -> new Company(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBoolean(5) ? Link.LINKED : Link.OFFERED, rs.getBoolean(6), rs.getBoolean(7)),
                userId, me.accountId(), userId, userId, me.accountId(), me.verified() && me.accountId() != null, me.email());
    }

    /** Another company of the same person, or null: the caller answers "not found", so that nobody learns whether a membership exists. */
    @Transactional(readOnly = true)
    public Membership linkedTo(UUID userId, UUID membershipId) {
        return jdbc.query("SELECT o.id, o.tenant_id FROM users m JOIN users o ON o.account_id = m.account_id WHERE m.id = ? AND o.id = ? AND o.id <> m.id",
                (rs, i) -> new Membership(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), userId, membershipId).stream().findFirst().orElse(null);
    }

    /** All memberships that share a password with this one, itself included. */
    @Transactional(readOnly = true)
    public List<Membership> sharing(UUID userId) {
        return jdbc.query("SELECT o.id, o.tenant_id FROM users m JOIN users o ON o.id = m.id OR o.account_id = m.account_id WHERE m.id = ? ORDER BY o.id",
                (rs, i) -> new Membership(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), userId);
    }

    /**
     * The address of a membership was just confirmed. It gets an account, or joins the one it has proved already by using its password. When another account has the
     * address with another password nothing happens: the person is shown the company and links it.
     */
    @Transactional
    public void confirmed(UUID userId) {
        Me me = me(userId);
        if (!me.verified() || me.accountId() != null) return;
        // Two confirmations at the same moment: the second waits here and then finds the account of the first.
        jdbc.update("INSERT INTO accounts (email, email_verified_at, password_hash) VALUES (?, now(), ?) ON CONFLICT (email) DO NOTHING", me.email(), me.passwordHash());
        int linked = jdbc.update("""
                UPDATE users u SET account_id = a.id FROM accounts a
                 WHERE u.id = ? AND u.account_id IS NULL AND a.email = ? AND a.password_hash = u.password_hash
                   AND NOT EXISTS (SELECT 1 FROM users x WHERE x.tenant_id = u.tenant_id AND x.account_id = a.id)""", userId, me.email());
        if (linked == 0) log.info("Membership {} has the address of an account and was not linked: the person decides", userId);
    }

    /** The password of one membership was set to {@code hash}. It is the person's password, so it now counts in every linked company. */
    @Transactional
    public void passwordChanged(UUID userId, String hash, Instant now) {
        jdbc.update("UPDATE accounts SET password_hash = ?, password_changed_at = ? WHERE id = (SELECT account_id FROM users WHERE id = ?)", hash, Timestamp.from(now), userId);
        jdbc.update("UPDATE users o SET password_hash = ?, version = o.version + 1 FROM users m WHERE m.id = ? AND o.account_id = m.account_id AND o.id <> m.id", hash, userId);
    }

    /** What the caller has to prove before {@link #link}. */
    public record Offer(UUID membershipId, UUID tenantId, String email, String passwordHash) {}

    @Transactional(readOnly = true)
    public Offer offer(UUID userId, UUID membershipId) {
        return jdbc.query("""
                SELECT o.id, o.tenant_id, o.email, o.password_hash FROM users m JOIN accounts a ON a.id = m.account_id
                  JOIN users o ON o.account_id IS NULL AND o.email_verified AND lower(btrim(o.email)) = a.email AND o.status = 'ACTIVE'
                 WHERE m.id = ? AND o.id = ?""",
                (rs, i) -> new Offer(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)), userId, membershipId).stream().findFirst().orElseThrow(Accounts::notFound);
    }

    /** Links an offered company. From now on it is opened with the password of the account. The caller has checked the password it had. */
    @Transactional
    public void link(UUID userId, UUID membershipId) {
        int n = jdbc.update("""
                UPDATE users o SET account_id = a.id, password_hash = a.password_hash, version = o.version + 1
                  FROM users m JOIN accounts a ON a.id = m.account_id
                 WHERE m.id = ? AND o.id = ? AND o.account_id IS NULL AND o.email_verified AND lower(btrim(o.email)) = a.email
                   AND NOT EXISTS (SELECT 1 FROM users x WHERE x.tenant_id = o.tenant_id AND x.account_id = a.id)""", userId, membershipId);
        if (n == 0) throw notFound();
    }

    /** Takes a company out again. It keeps the password it has, as its own, until the person changes one of the two. */
    @Transactional
    public Membership unlink(UUID userId, UUID membershipId) {
        Membership other = linkedTo(userId, membershipId);
        if (other == null) throw notFound();
        jdbc.update("UPDATE users SET account_id = NULL, version = version + 1 WHERE id = ?", other.userId());
        return other;
    }

    private Me me(UUID userId) {
        return jdbc.query("SELECT account_id, lower(btrim(email)), email_verified, password_hash FROM users WHERE id = ?",
                (rs, i) -> new Me(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getString(4)), userId).stream().findFirst().orElseThrow(Accounts::notFound);
    }

    public static HandyFlowException notFound() { return new HandyFlowException("Company not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
