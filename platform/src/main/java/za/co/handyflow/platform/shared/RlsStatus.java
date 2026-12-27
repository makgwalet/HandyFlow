package za.co.handyflow.platform.shared;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;

/** Where row-level security stands, read from the database. */
public record RlsStatus(boolean connectionsTellTheirCompany, String databaseUser, boolean databaseUserIgnoresRls, int tablesWithTenantId, int tablesCovered, List<String> uncoveredTables,
                        List<Module> modules, List<Finding> findings) {

    /** @param problems what was seen in the last seven days that ON or STRICT would refuse */
    public record Module(String module, int wave, String mode, Instant since, int tables, int problems) {}

    public record Finding(String module, String kind, String table, String caller, long times, Instant last) {}

    /** A superuser, or a role with BYPASSRLS, is never held back by row-level security: the policies would do nothing for the application. */
    static final String ROLE = "SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user";
    static final String TABLES = "SELECT table_name, covered FROM hf_rls_coverage WHERE has_tenant_id ORDER BY table_name";
    static final String MODULES = """
            SELECT m.module, m.wave, m.mode, m.changed_at, (SELECT count(*) FROM hf_rls_tables t WHERE t.module = m.module),
                   (SELECT count(*) FROM hf_rls_findings f JOIN hf_rls_tables t USING (table_name) WHERE t.module = m.module AND f.last_at > now() - interval '7 days')
              FROM hf_rls_modules m ORDER BY m.wave, m.module""";
    static final String FINDINGS = """
            SELECT t.module, f.kind, f.table_name, f.caller, f.seen, f.last_at FROM hf_rls_findings f LEFT JOIN hf_rls_tables t USING (table_name)
             ORDER BY f.last_at DESC, f.seen DESC, f.table_name LIMIT 200""";

    public static RlsStatus read(JdbcTemplate jdbc, boolean tells) {
        String user = jdbc.queryForObject("SELECT current_user", String.class);
        boolean ignores = Boolean.TRUE.equals(jdbc.queryForObject(ROLE, Boolean.class));
        List<String> all = new java.util.ArrayList<>(), open = new java.util.ArrayList<>();
        jdbc.query(TABLES, rs -> { all.add(rs.getString(1)); if (!rs.getBoolean(2)) open.add(rs.getString(1)); });
        List<Module> modules = jdbc.query(MODULES, (rs, i) -> new Module(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getInt(5), rs.getInt(6)));
        List<Finding> findings = jdbc.query(FINDINGS, (rs, i) -> new Finding(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getTimestamp(6).toInstant()));
        return new RlsStatus(tells, user, ignores, all.size(), all.size() - open.size(), open, modules, findings);
    }
}
