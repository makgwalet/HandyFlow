package za.co.handyflow.platform.shared;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

/** {@link ModuleRecords} for a module whose records are rows in its own tables. Counts only the given company's rows. */
public abstract class SqlModuleRecords implements ModuleRecords {

    /** @param table a name written in the module's own code, never one that came from a request */
    public record Kind(Group group, String label, String table, String tenantColumn) {
        public Kind {
            if (!table.matches("[a-z][a-z0-9_]*") || !tenantColumn.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("Not a table and column: " + table + ", " + tenantColumn);
        }

        /** For the few tables that keep the company in a column with another name. */
        public Kind tenantIn(String column) { return new Kind(group, label, table, column); }

        private String where() { return " FROM " + table + " WHERE " + tenantColumn + " = ?"; }
    }

    private final JdbcTemplate jdbc;
    private final String moduleKey;
    private final List<Kind> kinds;

    protected SqlModuleRecords(JdbcTemplate jdbc, String moduleKey, Kind... kinds) {
        this.jdbc = jdbc;
        this.moduleKey = moduleKey;
        this.kinds = List.of(kinds);
    }

    protected static Kind records(String label, String table) { return new Kind(Group.RECORDS, label, table, "tenant_id"); }

    protected static Kind recurring(String label, String table) { return new Kind(Group.RECURRING, label, table, "tenant_id"); }

    protected static Kind files(String label, String table) { return new Kind(Group.FILES, label, table, "tenant_id"); }

    @Override
    public final String moduleKey() { return moduleKey; }

    @Override
    public final List<Count> count(UUID tenantId) {
        return kinds.stream().map(k -> new Count(k.group(), k.label(), one("SELECT count(*)" + k.where(), Long.class, tenantId))).toList();
    }

    @Override
    public final boolean started(UUID tenantId) {
        return kinds.stream().anyMatch(k -> one("SELECT EXISTS (SELECT 1" + k.where() + ")", Boolean.class, tenantId));
    }

    private <T> T one(String sql, Class<T> type, UUID tenantId) {
        T value = jdbc.queryForObject(sql, type, tenantId);
        if (value == null) throw new IllegalStateException("No answer for " + moduleKey);
        return value;
    }
}
