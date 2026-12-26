package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Counts wrong admin passwords and wrong two-factor codes together, on admin_users. Five lock the sign-in for 15 minutes; it then ends by
 * itself and the count starts again. A failure is written in its own transaction, so the error that follows cannot undo it (H7).
 * A right password alone never clears the count, otherwise someone who knows the password could guess codes for ever; only a right code does.
 * All times use the database clock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminLockoutService {

    static final int ATTEMPTS = 5;
    static final int MINUTES = 15;

    static final String LOCKED_SQL = "SELECT count(*) FROM admin_users WHERE id = ? AND locked_until > LOCALTIMESTAMP";

    /** A lock that has run out starts a new count. While locked nothing is counted, so guessing cannot make the pause longer. */
    static final String FAILED_SQL = """
            UPDATE admin_users
               SET failed_attempts = CASE WHEN locked_until IS NULL THEN failed_attempts + 1 ELSE 1 END,
                   locked_until = CASE WHEN locked_until IS NULL AND failed_attempts + 1 >= ?
                                       THEN LOCALTIMESTAMP + make_interval(mins => ?) END,
                   updated_at = LOCALTIMESTAMP
             WHERE id = ? AND (locked_until IS NULL OR locked_until <= LOCALTIMESTAMP)
            """;

    static final String CLEAR_SQL = "UPDATE admin_users SET failed_attempts = 0, locked_until = NULL WHERE id = ?";

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean isLocked(UUID adminId) {
        Integer n = jdbc.queryForObject(LOCKED_SQL, Integer.class, adminId);
        return n != null && n > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(UUID adminId) {
        jdbc.update(FAILED_SQL, ATTEMPTS, MINUTES, adminId);
        if (isLocked(adminId)) log.warn("Admin sign-in locked for {} minutes after repeated failures admin={}", MINUTES, adminId);
    }

    /** Joins the caller's transaction on purpose: the caller has the same row open, and a second transaction would wait for it for ever. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void clear(UUID adminId) {
        jdbc.update(CLEAR_SQL, adminId);
    }
}
