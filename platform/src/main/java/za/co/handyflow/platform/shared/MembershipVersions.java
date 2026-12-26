package za.co.handyflow.platform.shared;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes "remove access" mean now. A token carries the access version of its membership ("acv") and the moment its rights were read ("rat"). The database raises the
 * version when anything about the person's access changes (triggers of V1529), and a token with a lower one is refused. The browser then renews it by itself, which
 * reads everything again.
 * <p>
 * Dates need no write to take effect, so the last start or end that has passed counts as a change too.
 * <p>
 * Cache: at most {@link #TTL_MS} old, cleared by {@link #forget} on the node that made the change and by time alone on the others. So a removal works within 15 seconds
 * everywhere. One small query for each active person every 15 seconds. If the database cannot be read, the last known answer counts, and without one the token does:
 * it lives 15 minutes at most.
 */
@Slf4j
@Component
public class MembershipVersions {

    public static final long TTL_MS = 15_000L;
    private static final int MANY = 20_000;

    /** @param changedAt microseconds since 1970 of the last start or end that has passed; 0 when there is none */
    record State(int version, boolean active, long changedAt, long readAt) {}

    private final JdbcTemplate jdbc;
    private final boolean enforce;
    private final Map<UUID, State> cache = new ConcurrentHashMap<>();
    private final java.util.function.LongSupplier clock;

    @org.springframework.beans.factory.annotation.Autowired
    public MembershipVersions(JdbcTemplate jdbc, @Value("${handyflow.access-version.enforce:true}") boolean enforce) { this(jdbc, enforce, System::currentTimeMillis); }

    /** With a clock of its own, for tests. */
    public MembershipVersions(JdbcTemplate jdbc, boolean enforce, java.util.function.LongSupplier clock) {
        this.jdbc = jdbc;
        this.enforce = enforce;
        this.clock = clock;
    }

    private static final String SQL = """
            SELECT u.access_version, (u.status = 'ACTIVE' AND (u.ends_at IS NULL OR u.ends_at > now())) AS active,
                   COALESCE((SELECT floor(extract(epoch FROM max(d.at)) * 1000000)::bigint
                      FROM role_assignments a CROSS JOIN LATERAL (VALUES (a.starts_at), (a.ends_at)) d (at)
                     WHERE a.membership_id = u.id AND a.revoked_at IS NULL AND d.at <= now()), 0) AS changed_at
              FROM users u WHERE u.id = ?""";

    /**
     * True when a token of this person may not be used any more.
     *
     * @param version  the "acv" claim; 0 for a token from before it existed
     * @param rightsAt the "rat" claim in microseconds, or the token's own time
     */
    public boolean refuses(UUID membershipId, int version, long rightsAt) {
        if (membershipId == null) return false;
        State s = state(membershipId);
        if (s == null || !(!s.active() || version < s.version() || rightsAt < s.changedAt())) return false;
        if (!enforce) log.info("ACCESS-VERSION-REPORT user={} token={} current={} active={} (would be refused when enforced)", membershipId, version, s.version(), s.active());
        return enforce;
    }

    /** Called where access is changed, so that this node does not wait for the time to pass. */
    public void forget(UUID membershipId) {
        cache.remove(membershipId);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
            // Another request may have read the old state again before this transaction was through.
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCompletion(int status) { cache.remove(membershipId); }
            });
    }

    private State state(UUID id) {
        long now = clock.getAsLong();
        State hit = cache.get(id);
        if (hit != null && now - hit.readAt() < TTL_MS) return hit;
        try {
            State fresh = jdbc.query(SQL, (rs, i) -> new State(rs.getInt(1), rs.getBoolean(2), rs.getLong(3), now), id).stream().findFirst().orElse(new State(Integer.MAX_VALUE, false, 0, now));
            if (cache.size() > MANY) cache.values().removeIf(s -> now - s.readAt() >= TTL_MS);
            cache.put(id, fresh);
            return fresh;
        } catch (RuntimeException e) {
            log.warn("ACCESS-VERSION could not be read for user {}: {}", id, e.getMessage());
            return hit;
        }
    }
}
