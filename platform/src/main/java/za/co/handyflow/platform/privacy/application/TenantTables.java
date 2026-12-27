package za.co.handyflow.platform.privacy.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Every table of the database as it is today, and which rows of it belong to one company. It reads the catalogue of the database each time, so a table that is added
 * tomorrow is in the export and in the retention schedule without a change here. A table that is not taken is always named, with the reason.
 */
@Component
@RequiredArgsConstructor
class TenantTables {

    record Column(String name, String type) {
        boolean bytes() { return type.equals("bytea"); }
        boolean text() { return type.startsWith("character") || type.equals("text"); }
    }

    /**
     * @param where   the rows of one company, with one ? for its id
     * @param leftOut why nothing of it is taken, or null
     */
    record Table(String name, String module, String where, List<Column> columns, String leftOut) {}

    /** Tables with a company in them that hold no record of the company. */
    private static final Map<String, String> TECHNICAL = new TreeMap<>(Map.ofEntries(
            Map.entry("refresh_tokens", "Sign-in secrets. Who signed in is in the access log"), Map.entry("password_reset_tokens", "Sign-in secrets"), Map.entry("email_verification_tokens", "Sign-in secrets"),
            Map.entry("mfa_challenges", "Sign-in secrets"), Map.entry("contract_signing_tokens", "One-time signing links. The signatures are in the contracts"), Map.entry("security_guard_tokens", "Sign-in secrets"),
            Map.entry("fuel_push_tokens", "Addresses of phones for messages"), Map.entry("security_guard_push_tokens", "Addresses of phones for messages"), Map.entry("worker_sessions", "Sign-in secrets"),
            Map.entry("idempotency_keys", "Technical: protects against sending twice"), Map.entry("login_lockouts", "Technical: counts wrong passwords"), Map.entry("whse_outbox_events", "Technical: messages on their way"),
            Map.entry("crm_webhook_outbox", "Technical: messages on their way"), Map.entry("company_exports", "Exports themselves"), Map.entry("company_export_parts", "Exports themselves"),
            Map.entry("admin_notifications", "HandyFlow's own notes to its staff"), Map.entry("admin_onboarding_sessions", "HandyFlow's own work list"), Map.entry("platform_inbox_access_log", "HandyFlow's own staff log"),
            Map.entry("platform_incident_notes", "HandyFlow's own notes about a support ticket"), Map.entry("platform_incident_state", "HandyFlow's own work list")));

    private static final Pattern FILE_KEY = Pattern.compile("(^|_)(storage_key|file_key|signature_key|executed_pdf_key)$");
    private static final Pattern SECRET = Pattern.compile("password|secret|(^|_)token(_enc)?$|token_hash|invite_token|^pin_|_pin$|(^|_)otp(_|$)|private_key|public_key|^api_key|_api_key|(code|key|session|invite|link|subject|id_number)_hash$|recovery");

    private final JdbcTemplate jdbc;

    static boolean fileKey(Column c) { return c.text() && FILE_KEY.matcher(c.name()).find(); }

    /** Values that open something. Only texts and bytes: whether a password was changed, and when, is not a secret. */
    static boolean secret(Column c) { return (c.text() || c.bytes() || c.type().equals("ARRAY")) && SECRET.matcher(c.name()).find(); }

    /** Every ordinary table, sorted by module and name. */
    List<Table> all() {
        Map<String, List<Column>> columns = new TreeMap<>();
        jdbc.query("""
                SELECT c.table_name, c.column_name, c.data_type FROM information_schema.columns c JOIN information_schema.tables t ON t.table_schema = c.table_schema AND t.table_name = c.table_name AND t.table_type = 'BASE TABLE'
                 WHERE c.table_schema = 'public' ORDER BY c.table_name, c.ordinal_position""", rs -> { columns.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new Column(rs.getString(2), rs.getString(3))); });
        Map<String, String> modules = new HashMap<>();
        jdbc.query("SELECT table_name, hf_rls_module_of(table_name) FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE'", rs -> { modules.put(rs.getString(1), rs.getString(2)); });
        // One column that points to one column of another table.
        record Link(String from, String column, String to, String key) {}
        List<Link> links = jdbc.query("""
                SELECT o.conrelid::regclass::text, a.attname, o.confrelid::regclass::text, b.attname FROM pg_constraint o
                  JOIN pg_attribute a ON a.attrelid = o.conrelid AND a.attnum = o.conkey[1] JOIN pg_attribute b ON b.attrelid = o.confrelid AND b.attnum = o.confkey[1]
                 WHERE o.contype = 'f' AND cardinality(o.conkey) = 1 AND o.connamespace = 'public'::regnamespace AND o.conrelid <> o.confrelid ORDER BY a.attnotnull DESC, a.attnum""",
                (rs, i) -> new Link(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));

        Map<String, String> where = new HashMap<>();
        for (var e : columns.entrySet()) if (e.getValue().stream().anyMatch(c -> c.name().equals("tenant_id") && c.type().equals("uuid"))) where.put(e.getKey(), "tenant_id = ?");
        where.put("tenants", "id = ?");
        // A table without a company belongs to the company of the record it hangs on. Nearest first.
        for (boolean more = true; more; ) {
            more = false;
            Map<String, String> found = new HashMap<>();
            for (Link l : links) if (!where.containsKey(l.from()) && !found.containsKey(l.from()) && where.containsKey(l.to()) && !shared(l.from()))
                found.put(l.from(), quoted(l.column()) + " IN (SELECT " + quoted(l.key()) + " FROM " + quoted(l.to()) + " WHERE " + where.get(l.to()) + ")");
            if (!found.isEmpty()) { where.putAll(found); more = true; }
        }
        List<Table> out = new ArrayList<>();
        for (var e : columns.entrySet()) {
            String t = e.getKey(), w = where.get(t);
            out.add(new Table(t, modules.getOrDefault(t, "platform"), w, e.getValue(), TECHNICAL.containsKey(t) ? TECHNICAL.get(t) : w == null ? "Holds nothing that belongs to one company" : null));
        }
        out.sort(java.util.Comparator.comparing(Table::module).thenComparing(Table::name));
        return out;
    }

    /** Lists of HandyFlow itself that point to a company's table by accident of history. */
    private static boolean shared(String table) { return table.startsWith("admin_") || table.startsWith("hf_") || Set.of("user_roles_before_v1529", "privacy_breaches", "privacy_breach_steps", "module_catalogue", "event_publication").contains(table); }

    /** Tables that lose rows, or a value, by themselves when rows of this one are deleted; with everything that hangs on those. */
    Map<String, Set<String>> takenAlong() {
        Map<String, Set<String>> direct = new HashMap<>();
        jdbc.query("SELECT confrelid::regclass::text, conrelid::regclass::text FROM pg_constraint WHERE contype = 'f' AND confdeltype IN ('c', 'n', 'd') AND connamespace = 'public'::regnamespace",
                rs -> { direct.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2)); });
        Map<String, Set<String>> all = new HashMap<>();
        for (String t : direct.keySet()) all.put(t, reach(t, direct));
        return all;
    }

    private static Set<String> reach(String from, Map<String, Set<String>> direct) {
        Set<String> seen = new HashSet<>();
        List<String> next = new ArrayList<>(direct.getOrDefault(from, Set.of()));
        while (!next.isEmpty()) { String t = next.remove(next.size() - 1); if (seen.add(t)) next.addAll(direct.getOrDefault(t, Set.of())); }
        return seen;
    }

    static String quoted(String name) { return '"' + name.replace("\"", "\"\"") + '"'; }

    static String list(Collection<Column> columns) { return String.join(", ", columns.stream().map(c -> quoted(c.name())).toList()); }
}
