package za.co.handyflow.platform.privacy.application;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.SupportAccessFacade;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The company's side of support sessions: what was opened, and whether health records, pay or identity numbers may be seen for a while. */
@Service
@RequiredArgsConstructor
public class SupportChoices {

    public record Allowed(UUID id, String shows, Instant until, String by, Instant at, boolean open) {}

    static final int PAGE = 50;
    static final int MOST_HOURS = 7 * 24;
    private static final Set<String> KINDS = Set.of("HEALTH", "PAYROLL", "IDENTITY");

    private final JdbcTemplate jdbc;
    private final SupportAccessFacade sessions;

    public List<SupportAccessFacade.Visit> visits(UUID tenant, Instant before) { return sessions.visits(tenant, before, PAGE); }

    @Transactional(readOnly = true)
    public List<Allowed> allowed(UUID tenant) {
        return jdbc.query("SELECT id, shows, until_at, allowed_name, allowed_at, (until_at > now() AND withdrawn_at IS NULL) FROM support_data_permissions WHERE tenant_id = ? ORDER BY allowed_at DESC LIMIT 50",
                (rs, i) -> new Allowed(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getBoolean(6)), tenant);
    }

    @Transactional
    public List<Allowed> allow(UUID tenant, Me me, String shows, int hours) {
        if (!KINDS.contains(String.valueOf(shows))) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose health records, pay or identity numbers.");
        if (hours < 1 || hours > MOST_HOURS) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose 1 hour to 7 days.");
        withdraw(tenant, me, shows);
        jdbc.update("INSERT INTO support_data_permissions (tenant_id, shows, until_at, allowed_by, allowed_name) VALUES (?, ?, now() + make_interval(hours => ?), ?, ?)", tenant, shows, hours, me.id(), me.name());
        PrivacyLog.write(jdbc, tenant, me.id(), me.name(), "SUPPORT_MAY_SEE", "SUPPORT", null, shows, Map.of("hours", hours));
        return allowed(tenant);
    }

    @Transactional
    public List<Allowed> stop(UUID tenant, Me me, String shows) {
        if (withdraw(tenant, me, shows) > 0) PrivacyLog.write(jdbc, tenant, me.id(), me.name(), "SUPPORT_MAY_NOT_SEE", "SUPPORT", null, shows, Map.of());
        return allowed(tenant);
    }

    private int withdraw(UUID tenant, Me me, String shows) { return jdbc.update("UPDATE support_data_permissions SET withdrawn_at = now(), withdrawn_by = ? WHERE tenant_id = ? AND shows = ? AND withdrawn_at IS NULL AND until_at > now()", me.id(), tenant, shows); }

    /** The company can shut the door itself. */
    @Transactional
    public void end(UUID tenant, Me me, UUID session) {
        if (sessions.endFor(tenant, session, me.name())) PrivacyLog.write(jdbc, tenant, me.id(), me.name(), "SUPPORT_SESSION_ENDED", "SUPPORT", session, null, Map.of());
    }
}
