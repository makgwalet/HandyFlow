package za.co.handyflow.platform.db;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Fails when a unique key on a number of a company table leaves out the company: the second company could then not create its first record.
 * Reads the migrations in order, so it needs no database. {@code NumbersPerCompanyIntegrationTest} asks the same of the finished database.
 */
class NumberKeysTest {

    @Test void everyNumberIsUniqueInsideItsCompany() throws IOException {
        Schema s = migrations();
        assertTrue(s.tables.size() > 1_900, "the migrations were not read: " + s.tables.size() + " tables");
        assertEquals(List.of(), s.wrong(), "Put tenant_id first in these unique keys. Only a number that must be unique on the whole platform goes on the list in NumberKeys");
    }

    @Test void theNamedListHoldsNothingThatIsGone() throws IOException {
        Set<String> alone = new TreeSet<>();
        migrations().keys.values().forEach(k -> k.columns.forEach(c -> alone.add(k.table + "." + c)));
        assertEquals(List.of(), NumberKeys.PLATFORM_WIDE.keySet().stream().filter(k -> !alone.contains(k)).sorted().toList());
    }

    @Test void noEntitySaysThatACompanyNumberIsUniqueByItself() throws IOException {
        Pattern table = Pattern.compile("@Table\\(\\s*name\\s*=\\s*\"(\\w+)\""), column = Pattern.compile("@Column\\(([^)]*)\\)"), name = Pattern.compile("name\\s*=\\s*\"(\\w+)\"");
        List<String> wrong = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String java = Files.readString(p);
                Matcher t = table.matcher(java);
                if (!java.contains("\"tenant_id\"") || !t.find()) continue;
                for (Matcher c = column.matcher(java); c.find(); ) {
                    Matcher n = name.matcher(c.group(1));
                    if (!c.group(1).matches("(?s).*unique\\s*=\\s*true.*") || !n.find()) continue;
                    String bad = NumberKeys.wrong(t.group(1), List.of(n.group(1)));
                    if (bad != null) wrong.add(p.getFileName() + ": " + bad);
                }
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test void eachWayOfWritingAWrongKeyIsFound() {
        String table = "CREATE TABLE jobs (id UUID PRIMARY KEY, tenant_id UUID NOT NULL, client_id UUID, price NUMERIC(10,2), job_number VARCHAR(50) NOT NULL";
        for (String sql : List.of(
                table + " UNIQUE);",
                table + ", UNIQUE (job_number));",
                table + ", CONSTRAINT uq_jobs UNIQUE (job_number, price));",
                table + "); CREATE UNIQUE INDEX uq_jobs ON jobs (job_number);",
                table + "); create unique index concurrently if not exists uq_jobs on public.jobs using btree (upper(job_number)) where price > 0;",
                table + "); ALTER TABLE jobs ADD CONSTRAINT uq_jobs UNIQUE (job_number);",
                table + "); ALTER TABLE jobs ADD COLUMN IF NOT EXISTS other_no TEXT UNIQUE;",
                "CREATE TABLE jobs (id UUID, job_number TEXT UNIQUE); ALTER TABLE jobs ADD COLUMN tenant_id UUID;"))
            assertEquals(1, read(sql).wrong().size(), sql);
    }

    @Test void aRightKeyAndARepairedKeyAreLeftAlone() {
        String table = "CREATE TABLE jobs (id UUID PRIMARY KEY, tenant_id UUID NOT NULL, client_id UUID, email TEXT UNIQUE, job_number VARCHAR(50) NOT NULL";
        for (String sql : List.of(
                table + ", UNIQUE (tenant_id, job_number));",
                table + ", UNIQUE (client_id, job_number));",
                table + "); -- CREATE UNIQUE INDEX uq_jobs ON jobs (job_number);",
                table + "); CREATE UNIQUE INDEX uq_jobs ON jobs (COALESCE(tenant_id, '0'::uuid), job_number);",
                table + "); CREATE UNIQUE INDEX uq_jobs ON jobs (job_number); DROP INDEX CONCURRENTLY IF EXISTS uq_jobs;",
                table + " UNIQUE); ALTER TABLE jobs DROP CONSTRAINT IF EXISTS jobs_job_number_key;",
                "CREATE TABLE plans (id UUID, plan_code TEXT UNIQUE);"))
            assertEquals(List.of(), read(sql).wrong(), sql);
    }

    @Test void everyInvoiceAndCreditNoteNumberExistsOnceInACompany() throws IOException {
        assertEquals(List.of(), migrations().canRepeat(), "Add a unique key on (tenant_id, number). A number that the table only copies from another record goes on the list NOT_ITS_OWN in NumberKeys, with the reason");
    }

    @Test void theListOfCopiedNumbersHoldsNothingThatIsGone() throws IOException {
        Schema s = migrations();
        assertEquals(List.of(), NumberKeys.NOT_ITS_OWN.keySet().stream().filter(k -> !s.tables.getOrDefault(k.split("\\.")[0], Set.of()).contains(k.split("\\.")[1])).sorted().toList());
    }

    @Test void anInvoiceTableWithoutTheRightKeyIsFound() {
        String table = "CREATE TABLE job_invoices (id UUID PRIMARY KEY, tenant_id UUID NOT NULL, client_id UUID, status TEXT, number_repeated BOOLEAN, invoice_number TEXT";
        for (String sql : List.of(
                table + ");",
                table + ", UNIQUE (client_id, invoice_number));",
                table + ", UNIQUE (tenant_id, client_id, invoice_number));",
                table + "); CREATE UNIQUE INDEX uq_ji ON job_invoices (tenant_id, invoice_number) WHERE status <> 'CANCELLED';",
                table + "); CREATE UNIQUE INDEX uq_ji ON job_invoices (tenant_id, invoice_number); DROP INDEX uq_ji;",
                "CREATE TABLE job_credit_notes (id UUID, tenant_id UUID, number INTEGER);"))
            assertEquals(1, read(sql).canRepeat().size(), sql);
        for (String sql : List.of(
                table + ", UNIQUE (tenant_id, invoice_number));",
                table + "); CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_ji ON job_invoices (tenant_id, invoice_number) WHERE NOT number_repeated;",
                table + "); CREATE UNIQUE INDEX uq_ji ON job_invoices (tenant_id, invoice_number) WHERE invoice_number IS NOT NULL;",
                "CREATE TABLE vat_rates (id UUID, tenant_id UUID, number INTEGER);"))
            assertEquals(List.of(), read(sql).canRepeat(), sql);
    }

    // ── reading SQL ───────────────────────────────────────────────────────────

    private record Key(String table, List<String> columns, String where) {
        Key(String table, List<String> columns) { this(table, columns, null); }
    }

    private static final class Schema {
        final Map<String, Set<String>> tables = new HashMap<>();
        final Map<String, Key> keys = new TreeMap<>();

        List<String> wrong() {
            List<String> out = new ArrayList<>();
            keys.forEach((name, k) -> {
                if (!tables.getOrDefault(k.table, Set.of()).contains("tenant_id")) return;
                String bad = NumberKeys.wrong(k.table, k.columns);
                if (bad != null) out.add(name + " on " + bad);
            });
            return out;
        }

        /** Invoice and credit note numbers that the database would accept twice in one company. */
        List<String> canRepeat() {
            List<String> out = new ArrayList<>();
            new TreeMap<>(tables).forEach((table, columns) -> {
                if (columns.contains("tenant_id")) columns.stream().filter(c -> NumberKeys.isInvoiceNumber(table, c) && !NumberKeys.NOT_ITS_OWN.containsKey(table + "." + c)).sorted()
                        .filter(c -> keys.values().stream().noneMatch(k -> k.table.equals(table) && NumberKeys.onceInCompany(c, k.columns, k.where))).forEach(c -> out.add(table + "." + c));
            });
            return out;
        }
    }

    private static final String NAME = "(?:if (?:not )?exists )?(?:only )?(?:public\\.)?(\\w+)";
    private static final Pattern EVENT = Pattern.compile("\\bcreate table " + NAME + " ?\\(|\\bcreate unique index (?:concurrently )?" + NAME + " on " + NAME
            + "(?: using \\w+)? ?\\(|\\balter table " + NAME + " ([^;]*)|\\bdrop index (?:concurrently )?(?:if exists )?([\\w., ]+)|\\bdrop table " + NAME);

    private static Schema migrations() throws IOException {
        StringBuilder all = new StringBuilder();
        List<Path> files = new ArrayList<>(MigrationVersionsTest.files());
        files.removeIf(p -> version(p) == null);
        files.sort(Comparator.comparing(NumberKeysTest::version));
        for (Path p : files) all.append(Files.readString(p)).append("\n;\n");
        return read(all.toString());
    }

    private static BigInteger version(Path p) {
        Matcher m = MigrationVersionsTest.NAME.matcher(p.getFileName().toString());
        return m.matches() ? new BigInteger(m.group(1).split("_")[0]) : null;
    }

    private static Schema read(String text) {
        String sql = text.replaceAll("--[^\\n]*", " ").replaceAll("(?s)/\\*.*?\\*/", " ").replace("\"", "").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        Schema s = new Schema();
        for (Matcher m = EVENT.matcher(sql); m.find(); ) {
            if (m.group(1) != null) { if (!s.tables.containsKey(m.group(1))) table(s, m.group(1), inside(sql, m.end())); }
            else if (m.group(2) != null) {
                String cols = inside(sql, m.end());
                Matcher where = Pattern.compile("^ ?(?:include ?\\([^)]*\\) ?)?where ([^;]*)").matcher(sql).region(Math.min(sql.length(), m.end() + cols.length() + 1), sql.length()).useAnchoringBounds(true);
                s.keys.putIfAbsent(m.group(2), new Key(m.group(3), words(cols), where.find() ? where.group(1) : null));
            }
            else if (m.group(4) != null) alter(s, m.group(4), m.group(5));
            else if (m.group(6) != null) for (String n : m.group(6).split(",")) s.keys.remove(n.trim().split(" ")[0].replace("public.", ""));
            else { s.tables.remove(m.group(7)); s.keys.values().removeIf(k -> k.table.equals(m.group(7))); }
        }
        return s;
    }

    private static void table(Schema s, String table, String body) {
        s.tables.put(table, new HashSet<>());
        for (String item : parts(body)) definition(s, table, item);
    }

    private static final Pattern RENAMED = Pattern.compile("rename (?:(to)|constraint (\\w+) to|(?:column )?(\\w+) to) (\\w+)");

    private static void alter(Schema s, String table, String actions) {
        Matcher r = RENAMED.matcher(actions);
        if (r.find()) {
            if (r.group(1) != null) {
                Set<String> cols = s.tables.remove(table);
                if (cols != null) s.tables.put(r.group(4), cols);
                s.keys.replaceAll((n, k) -> k.table.equals(table) ? new Key(r.group(4), k.columns, k.where) : k);
            } else if (r.group(2) != null) { Key k = s.keys.remove(r.group(2)); if (k != null) s.keys.put(r.group(4), k); }
            else {
                if (s.tables.getOrDefault(table, new HashSet<>()).remove(r.group(3))) s.tables.get(table).add(r.group(4));
                s.keys.replaceAll((n, k) -> k.table.equals(table) ? new Key(table, k.columns.stream().map(c -> c.equals(r.group(3)) ? r.group(4) : c).toList(), k.where) : k);
            }
            return;
        }
        for (String a : parts(actions)) {
            if (a.startsWith("add ")) definition(s, table, a.replaceFirst("^add (column )?(if not exists )?", ""));
            else if (a.startsWith("drop constraint")) s.keys.remove(a.replaceFirst("^drop constraint (if exists )?", "").split(" ")[0]);
            else if (a.startsWith("drop ")) {
                String c = a.replaceFirst("^drop (column )?(if exists )?", "").split(" ")[0];
                s.tables.getOrDefault(table, new HashSet<>()).remove(c);
                s.keys.values().removeIf(k -> k.table.equals(table) && k.columns.contains(c));
            }
        }
    }

    private static final Pattern RULE = Pattern.compile("^(?:constraint (\\w+) )?unique (?:nulls not distinct )?\\((.*)\\)");

    /** One line of a table: a column, or a rule over several columns. */
    private static void definition(Schema s, String table, String item) {
        Matcher rule = RULE.matcher(item.replace("unique(", "unique ("));
        if (rule.find()) { List<String> c = words(rule.group(2)); s.keys.put(rule.group(1) != null ? rule.group(1) : made(table, c), new Key(table, c)); return; }
        String first = item.split("[ (]")[0];
        if (Set.of("constraint", "primary", "foreign", "check", "exclude", "like", "unique", "").contains(first)) return;
        s.tables.computeIfAbsent(table, t -> new HashSet<>()).add(first);
        if (Pattern.compile("\\bunique\\b").matcher(item.replaceAll("'[^']*'", "")).find()) s.keys.put(made(table, List.of(first)), new Key(table, List.of(first)));
    }

    /** The name PostgreSQL gives a key without one. */
    private static String made(String table, List<String> columns) { return table + "_" + String.join("_", columns) + "_key"; }

    private static List<String> words(String s) { return List.of(s.replaceAll("'[^']*'", "").replaceAll("::\\w+", "").trim().split("\\W+")); }

    /** From just after an opening bracket to the bracket that closes it. */
    private static String inside(String sql, int from) {
        int depth = 1, i = from;
        for (boolean quoted = false; i < sql.length() && depth > 0; i++) {
            char c = sql.charAt(i);
            if (c == '\'') quoted = !quoted;
            else if (!quoted && c == '(') depth++;
            else if (!quoted && c == ')') depth--;
        }
        return sql.substring(from, Math.max(from, i - 1));
    }

    private static List<String> parts(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0, start = 0;
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'') quoted = !quoted;
            else if (quoted) continue;
            else if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ',' && depth == 0) { out.add(s.substring(start, i).trim()); start = i + 1; }
        }
        out.add(s.substring(start).trim());
        return out;
    }
}
