package za.co.handyflow.platform.auditor.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Reference numbers (ER-0005, Q-0003) are "highest so far + 1". Two people creating at the same moment could both read the same highest
 * number, and one would fail on the unique constraint. This takes a lock, held until the surrounding transaction ends, so the second
 * waits and then sees the first one's number. Must be called inside a transaction.
 */
@Component
@RequiredArgsConstructor
public class AuditorNumberLock {

    private final JdbcTemplate jdbc;

    public void lock(UUID tenantId, String series) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "auditor:" + series + ":" + tenantId);
    }
}
