package za.co.handyflow.platform.db;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** V1550 and V1551 on a database that already holds repeated invoice numbers. Needs Docker; skipped, not failed, without it. */
@Testcontainers(disabledWithoutDocker = true)
class InvoiceNumberMigrationIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static void migrateTo(String version) {
        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()).locations("classpath:db/migration").outOfOrder(true).target(version)
                .configuration(Map.of("flyway.postgresql.transactional.lock", "false")).initSql("SET app.rls_bypass = 'on'").load().migrate();
    }

    @Test void theSeriesStartsAboveTheHighestNumberAndRepeatsStayAsTheyAre() throws SQLException {
        migrateTo("1549");
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        try (Connection c = open(); Statement s = c.createStatement()) {
            invoice(s, one, "RAI00001", 1);
            invoice(s, one, "RAI00001", 2);   // another client of the same agency
            invoice(s, one, "RAI00007", 3);
            invoice(s, two, "RAI00001", 1);
            migrateTo("1551");
            assertEquals("7", one(s, "SELECT last_value FROM tenant_number_sequences WHERE sequence_name = 'RECRUITMENTAGENCY_INVOICE' AND tenant_id = '" + one + "'"));
            assertEquals("1", one(s, "SELECT last_value FROM tenant_number_sequences WHERE sequence_name = 'RECRUITMENTAGENCY_INVOICE' AND tenant_id = '" + two + "'"));
            assertEquals("RAI00001 f,RAI00001 t,RAI00007 f", one(s, "SELECT string_agg(invoice_number || ' ' || left(number_repeated::text, 1), ',' ORDER BY created_at) FROM reca_invoices WHERE tenant_id = '" + one + "'"));
            assertEquals("23505", assertThrows(SQLException.class, () -> invoice(s, one, "RAI00001", 4)).getSQLState());
        }
    }

    private static void invoice(Statement s, UUID company, String number, int day) throws SQLException {
        s.executeUpdate("INSERT INTO reca_invoices (tenant_id, client_id, invoice_number, description, invoice_date, due_date, subtotal, vat_amount, total, kind, created_at) VALUES ('" + company
                + "', gen_random_uuid(), '" + number + "', 'Fee', current_date, current_date, 100, 0, 100, 'TEMP', timestamp '2026-01-01' + interval '" + day + " days')");
    }

    private static String one(Statement s, String sql) throws SQLException { ResultSet r = s.executeQuery(sql); r.next(); return r.getString(1); }

    private static Connection open() throws SQLException {
        Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        try (Statement s = c.createStatement()) { s.execute("SET session_replication_role = replica"); }
        return c;
    }
}
