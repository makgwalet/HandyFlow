package za.co.handyflow.platform.billing.invoicing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.PlatformStaffFacade;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

/** Writes subscription_events: every subscription change, with who, why, before and after. The table refuses updates and deletes. */
@Component
@RequiredArgsConstructor
public class SubscriptionEvents {

    enum Actor { CUSTOMER, STAFF, SYSTEM }

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Clock clock;

    /** Something the platform did by itself. */
    public void system(UUID tenant, String kind, String reason) { write(tenant, kind, null, Actor.SYSTEM, PlatformStaffFacade.SYSTEM_ID, reason, null, null, null); }

    void write(UUID tenant, String kind, String moduleKey, Actor actor, UUID actorId, String reason, Map<String, ?> before, Map<String, ?> after, BigDecimal monthlyChange) {
        jdbc.update("""
            INSERT INTO subscription_events (tenant_id, kind, module_key, actor_kind, actor_id, reason, before, after, monthly_change, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)
            """, tenant, kind, moduleKey, actor.name(), actorId, reason, text(before), text(after), monthlyChange, Timestamp.from(clock.instant()));
    }

    private String text(Map<String, ?> m) {
        if (m == null) return null;
        try { return json.writeValueAsString(m); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
