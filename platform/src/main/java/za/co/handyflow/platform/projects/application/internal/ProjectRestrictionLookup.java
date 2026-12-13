package za.co.handyflow.platform.projects.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads and writes the per-tenant "restrict projects to their members" choice (table project_settings).
 * Answers are kept for 30 seconds so a list page does not add a query per row; a change made here is seen at once on this node
 * and within 30 seconds on the others.
 */
@Component
public class ProjectRestrictionLookup {

    private static final Duration KEEP = Duration.ofSeconds(30);

    private record Cached(boolean restricted, long at) {}

    private final JdbcTemplate jdbc;
    private final boolean defaultForNewTenants;
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    public ProjectRestrictionLookup(JdbcTemplate jdbc,
                                    @Value("${app.projects.restrict-to-members:true}") boolean defaultForNewTenants) {
        this.jdbc = jdbc;
        this.defaultForNewTenants = defaultForNewTenants;
    }

    public boolean restricted(UUID tenantId) {
        long now = System.nanoTime();
        Cached c = cache.get(tenantId);
        if (c != null && now - c.at < KEEP.toNanos()) return c.restricted;
        List<Boolean> rows = jdbc.queryForList(
                "SELECT restrict_to_members FROM project_settings WHERE tenant_id = ?", Boolean.class, tenantId);
        boolean value = ProjectRestrictionRules.resolve(rows.isEmpty() ? null : rows.get(0), defaultForNewTenants);
        cache.put(tenantId, new Cached(value, now));
        return value;
    }

    public void set(UUID tenantId, boolean restricted) {
        jdbc.update("""
                INSERT INTO project_settings (tenant_id, restrict_to_members, updated_at) VALUES (?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET restrict_to_members = EXCLUDED.restrict_to_members, updated_at = now()
                """, tenantId, restricted);
        cache.put(tenantId, new Cached(restricted, System.nanoTime()));
    }
}
