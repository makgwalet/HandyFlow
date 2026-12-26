package za.co.handyflow.platform.billing.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.dto.CancelPreviewResponse.Linked;
import za.co.handyflow.platform.shared.ModuleRecords;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * What a company has in a module and who uses it. The modules count their own records ({@link ModuleRecords}); billing knows none of their tables.
 * Do not call it inside a transaction: a count that fails would spoil the rest of it.
 */
@Slf4j
@Component
public class ModuleImpact {

    /** People who could work in the module: active, with a role that holds one of its permissions. */
    private static final String PEOPLE_SQL = """
            SELECT p.module_key, count(DISTINCT u.id) AS people
              FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id
             WHERE u.tenant_id = ? AND u.status = 'ACTIVE' GROUP BY p.module_key
            """;

    private static final String LINKED_SQL = """
            SELECT c.key, COALESCE(c.short_name, c.name) AS name, l.module_key = c.key AND l.kind = 'NEEDS' AS needs_it
              FROM module_links l JOIN module_catalogue c ON c.key = CASE WHEN l.module_key = ? THEN l.other_key ELSE l.module_key END
             WHERE (l.module_key = ? OR l.other_key = ?)
               AND (c.kind <> 'SOLD' OR EXISTS (SELECT 1 FROM tenant_modules t WHERE t.tenant_id = ? AND t.module_key = c.key
                                                   AND (t.status = 'ACTIVE' OR t.legacy_access OR (t.status = 'TRIAL' AND t.trial_ends_at > ?))))
             ORDER BY needs_it DESC, name
            """;

    private final Map<String, ModuleRecords> byModule = new HashMap<>();
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ModuleImpact(List<ModuleRecords> modules, JdbcTemplate jdbc, Clock clock) {
        for (ModuleRecords m : modules) if (byModule.put(m.moduleKey(), m) != null) throw new IllegalStateException("Two record counts for module " + m.moduleKey());
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Empty when the module has no count of its own or the count failed. That means not known, not none. */
    public Optional<List<ModuleRecords.Count>> records(UUID tenant, String moduleKey) { return ask(tenant, moduleKey, m -> m.count(tenant)); }

    /** Whether anything was entered yet; empty when not known. */
    public Optional<Boolean> started(UUID tenant, String moduleKey) { return ask(tenant, moduleKey, m -> m.started(tenant)); }

    private <T> Optional<T> ask(UUID tenant, String moduleKey, Function<ModuleRecords, T> question) {
        ModuleRecords module = byModule.get(moduleKey);
        if (module == null) return Optional.empty();
        try {
            return Optional.of(question.apply(module));
        } catch (RuntimeException e) {
            log.warn("Records of module {} could not be counted for tenant {}", moduleKey, tenant, e);
            return Optional.empty();
        }
    }

    public Map<String, Integer> people(UUID tenant) {
        Map<String, Integer> out = new HashMap<>();
        jdbc.query(PEOPLE_SQL, (rs, i) -> out.put(rs.getString("module_key"), rs.getInt("people")), tenant);
        return out;
    }

    /** The company's other modules that work with this one, the ones that need it first. */
    public List<Linked> linked(UUID tenant, String moduleKey) {
        return jdbc.query(LINKED_SQL, (rs, i) -> new Linked(rs.getString("key"), rs.getString("name"), rs.getBoolean("needs_it")), moduleKey, moduleKey, moduleKey, tenant, Timestamp.from(clock.instant()));
    }
}
