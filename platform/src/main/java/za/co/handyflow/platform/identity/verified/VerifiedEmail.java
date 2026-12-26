package za.co.handyflow.platform.identity.verified;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Whether someone has confirmed their email address, and from when that matters. Companies from before V1527 have until tenants.email_check_from; for the
 * others it matters from the first day. Read from the database each time, so that it works the moment the link is opened.
 */
@Service
@RequiredArgsConstructor
public class VerifiedEmail {

    /** @param from null: already */
    public record State(boolean verified, Instant from) {
        public boolean blocks(Instant now) { return !verified && (from == null || !now.isBefore(from)); }
    }

    private final JdbcTemplate jdbc;

    public State of(UUID tenantId, UUID userId) {
        List<State> found = jdbc.query("SELECT u.email_verified, t.email_check_from FROM users u JOIN tenants t ON t.id = u.tenant_id WHERE u.id = ? AND u.tenant_id = ?", (rs, i) -> {
            Timestamp from = rs.getTimestamp(2);
            return new State(rs.getBoolean(1), from == null ? null : from.toInstant());
        }, userId, tenantId);
        return found.isEmpty() ? new State(true, null) : found.get(0);   // not a person of this company, such as a key: other rules decide
    }

    public void require(UUID tenantId, UUID userId, VerifiedEmailPaths.Action action) {
        if (of(tenantId, userId).blocks(Instant.now()))
            throw new HandyFlowException("Confirm your email address before you " + action.words + ". We can send you a new link from your profile.", HttpStatus.CONFLICT, "EMAIL_NOT_VERIFIED");
    }
}
