package za.co.handyflow.platform.db;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each company numbers its own records from 1 (V1542), and an invoice number exists once in a company (V1551). Needs Docker; skipped, not failed, without it. */
@Testcontainers(disabledWithoutDocker = true)
class NumbersPerCompanyIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Map<String, String> NUMBERED = Map.of("fm_work_orders", "work_order_number", "fm_invoices", "invoice_number",
            "fm_credit_notes", "credit_note_number", "facility_work_orders", "work_order_number", "bk_invoices", "invoice_number",
            "reca_invoices", "invoice_number", "pay_fee_notes", "invoice_number", "lp_invoices", "invoice_number", "insbrok_commission_invoices", "invoice_number", "lease_transactions", "invoice_number");

    @BeforeAll static void migrate() {
        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()).locations("classpath:db/migration").outOfOrder(true)
                .configuration(Map.of("flyway.postgresql.transactional.lock", "false"))
                .initSql("SET app.rls_bypass = 'on'").load().migrate();
    }

    @Test void twoCompaniesEachCreateAFirstWorkOrder() throws SQLException {
        try (Connection c = open()) {
            assertEquals("WO-00001", workOrder(c, UUID.randomUUID()));
            assertEquals("WO-00001", workOrder(c, UUID.randomUUID()));
        }
    }

    @Test void theSameNumberFitsInTwoCompaniesAndOnlyOnceInOne() throws SQLException {
        try (Connection c = open()) {
            for (Map.Entry<String, String> n : NUMBERED.entrySet()) {
                UUID mine = UUID.randomUUID();
                String number = "ACME-" + mine.toString().substring(0, 8);
                insert(c, n.getKey(), n.getValue(), mine, number);
                insert(c, n.getKey(), n.getValue(), UUID.randomUUID(), number);
                SQLException twice = assertThrows(SQLException.class, () -> insert(c, n.getKey(), n.getValue(), mine, number), n.getKey());
                assertEquals("23505", twice.getSQLState(), n.getKey());
            }
        }
    }

    @Test void fiftyAtOnceInTwoCompaniesGiveEachNumberOnce() throws Exception {
        List<UUID> companies = List.of(UUID.randomUUID(), UUID.randomUUID());
        CountDownLatch ready = new CountDownLatch(50), go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(50);
        try {
            List<Future<String>> made = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                UUID company = companies.get(i % 2);
                made.add(pool.submit(() -> {
                    try (Connection c = open()) {
                        ready.countDown();
                        go.await();
                        return company + " " + workOrder(c, company);
                    }
                }));
            }
            ready.await();
            go.countDown();
            List<String> got = new ArrayList<>();
            for (Future<String> f : made) got.add(f.get());
            List<String> expected = new ArrayList<>();
            for (UUID company : companies) for (int i = 1; i <= 25; i++) expected.add(company + " WO-%05d".formatted(i));
            assertEquals(expected.stream().sorted().toList(), got.stream().sorted().toList());
        } finally { pool.shutdownNow(); }
    }

    /** The finished database, so that a key made by a script inside a migration is seen too. */
    @Test void noCompanyTableHasANumberThatIsUniqueWithoutTheCompany() throws SQLException {
        List<String> wrong = new ArrayList<>();
        int read = 0;
        try (Connection c = open(); Statement s = c.createStatement(); ResultSet r = s.executeQuery("""
                SELECT t.relname, k.relname, regexp_replace(pg_get_indexdef(i.indexrelid), ' WHERE .*$', '')
                FROM pg_index i JOIN pg_class t ON t.oid = i.indrelid JOIN pg_class k ON k.oid = i.indexrelid
                WHERE i.indisunique AND NOT i.indisprimary AND t.relnamespace = 'public'::regnamespace
                  AND EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = t.oid AND a.attname = 'tenant_id' AND NOT a.attisdropped)""")) {
            while (r.next()) {
                read++;
                String def = r.getString(3);
                String bad = NumberKeys.wrong(r.getString(1), List.of(def.substring(def.indexOf('(') + 1).replaceAll("'[^']*'", "").split("\\W+")));
                if (bad != null) wrong.add(r.getString(2) + " on " + bad);
            }
        }
        assertTrue(read > 500, "keys read: " + read);
        assertEquals(List.of(), wrong);
    }

    /** The same question as NumberKeysTest, asked of the finished database. */
    @Test void everyInvoiceAndCreditNoteNumberExistsOnceInACompany() throws SQLException {
        Map<String, Boolean> once = new java.util.TreeMap<>();
        try (Connection c = open(); Statement s = c.createStatement(); ResultSet r = s.executeQuery("""
                SELECT t.relname, a.attname, pg_get_indexdef(i.indexrelid), pg_get_expr(i.indpred, i.indrelid)
                FROM pg_attribute a JOIN pg_class t ON t.oid = a.attrelid LEFT JOIN pg_index i ON i.indrelid = t.oid AND i.indisunique AND i.indisvalid
                WHERE t.relkind = 'r' AND t.relnamespace = 'public'::regnamespace AND a.attnum > 0 AND NOT a.attisdropped
                  AND EXISTS (SELECT 1 FROM pg_attribute x WHERE x.attrelid = t.oid AND x.attname = 'tenant_id' AND NOT x.attisdropped)""")) {
            while (r.next()) {
                String table = r.getString(1), column = r.getString(2), def = r.getString(3);
                if (!NumberKeys.isInvoiceNumber(table, column) || NumberKeys.NOT_ITS_OWN.containsKey(table + "." + column)) continue;
                String cols = def == null ? "" : def.replaceAll(" WHERE .*$", "").replaceAll("^[^(]*\\(|\\)$", "");
                once.merge(table + "." + column, NumberKeys.onceInCompany(column, List.of(cols.split(", ")), r.getString(4)), Boolean::logicalOr);
            }
        }
        assertTrue(once.size() >= 20, "numbers read: " + once.keySet());
        assertEquals(List.of(), once.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey).toList());
    }

    /** Repeats from before V1551 stay as they are; the number itself cannot be used again, and a settled one goes back into the key. */
    @Test void anOldRepeatStaysAndItsNumberIsRefusedToANewInvoice() throws SQLException {
        try (Connection c = open(); Statement s = c.createStatement()) {
            UUID mine = UUID.randomUUID();
            for (String table : List.of("reca_invoices", "pay_fee_notes", "lp_invoices", "insbrok_commission_invoices", "lease_transactions")) {
                insert(c, table, "invoice_number", mine, "OLD-1");
                insert(c, table, "invoice_number", mine, "TMP-1");
                assertEquals(1, s.executeUpdate("UPDATE " + table + " SET number_repeated = TRUE, invoice_number = 'OLD-1' WHERE tenant_id = '" + mine + "' AND invoice_number = 'TMP-1'"));
                assertThrows(SQLException.class, () -> insert(c, table, "invoice_number", mine, "OLD-1"), table);
                assertThrows(SQLException.class, () -> s.executeUpdate("UPDATE " + table + " SET number_repeated = FALSE WHERE tenant_id = '" + mine + "' AND number_repeated"), table);
                assertEquals(1, s.executeUpdate("UPDATE " + table + " SET number_repeated = FALSE, invoice_number = 'OLD-1/2' WHERE tenant_id = '" + mine + "' AND number_repeated"));
            }
        }
    }

    @Test void theNewKeysAreReadyAndTheOldOnesAreGone() throws SQLException {
        try (Connection c = open(); Statement s = c.createStatement()) {
            ResultSet r = s.executeQuery("SELECT count(*) FILTER (WHERE x.relname LIKE '%\\_tenant\\_number' AND i.indisvalid AND i.indisunique), count(*) FILTER (WHERE x.relname NOT LIKE '%\\_tenant\\_number') "
                    + "FROM pg_class x JOIN pg_index i ON i.indexrelid = x.oid WHERE x.relname IN ('uq_fm_work_orders_tenant_number', 'uq_fm_invoices_tenant_number', 'uq_fm_credit_notes_tenant_number', "
                    + "'uq_facility_work_orders_tenant_number', 'uq_bk_invoices_tenant_number', 'uq_fm_wo_number', 'uq_fm_invoices_number', 'uq_fm_credit_notes_number', "
                    + "'facility_work_orders_work_order_number_key', 'uq_bk_invoices_number')");
            r.next();
            assertEquals("5 0", r.getInt(1) + " " + r.getInt(2));
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /** The statement of TenantSequenceService and the format of FmNumberGenerator. */
    private static String workOrder(Connection c, UUID company) throws SQLException {
        String number;
        try (PreparedStatement p = c.prepareStatement("INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at) VALUES (?, 'FM_WORKORDER', 1, now()) "
                + "ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = tenant_number_sequences.last_value + 1, updated_at = now() RETURNING last_value")) {
            p.setObject(1, company);
            ResultSet r = p.executeQuery();
            r.next();
            number = "WO-%05d".formatted(r.getLong(1));
        }
        insert(c, "fm_work_orders", "work_order_number", company, number);
        return number;
    }

    /** A row with this number and a filler in every other column that must have a value. */
    private static void insert(Connection c, String table, String numberColumn, UUID company, String number) throws SQLException {
        StringBuilder names = new StringBuilder("tenant_id, " + numberColumn), values = new StringBuilder("'" + company + "', '" + number + "'");
        if (table.equals("reca_invoices")) { names.append(", kind"); values.append(", 'TEMP'"); }   // one for a placement needs the placement
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT column_name, data_type FROM information_schema.columns WHERE table_schema = 'public' AND table_name = '" + table
                + "' AND is_nullable = 'NO' AND column_default IS NULL AND column_name NOT IN ('tenant_id', '" + numberColumn + "')")) {
            while (r.next()) {
                names.append(", ").append(r.getString(1));
                String type = r.getString(2);
                values.append(r.getString(1).equals("tx_type") ? ", 'CHARGE'" : type.equals("uuid") ? ", gen_random_uuid()" : type.equals("date") || type.startsWith("timestamp") ? ", now()" : type.startsWith("char") || type.equals("text") ? ", 'x'" : r.getString(1).contains("vat") ? ", 0" : ", 1");   // an amount without VAT adds up
            }
        }
        try (Statement s = c.createStatement()) { s.executeUpdate("INSERT INTO " + table + " (" + names + ") VALUES (" + values + ")"); }
    }

    /** The clients and sites that these rows would point to are left out: only the numbers matter here. */
    private static Connection open() throws SQLException {
        Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        try (Statement s = c.createStatement()) { s.execute("SET session_replication_role = replica"); }
        return c;
    }
}
