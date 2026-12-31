package za.co.handyflow.platform.marketing.application.internal;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** V1543 on contacts from before it, and the two scripts for the owner. Needs Docker; skipped, not failed, without it. */
@Testcontainers(disabledWithoutDocker = true)
class PastUnsubscribesMigrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Path DOCS = Path.of("../docs/marketing");
    private static int n;
    private DriverManagerDataSource db;
    private JdbcTemplate jdbc;
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), campaign = UUID.randomUUID(), staff = UUID.randomUUID();

    @BeforeEach void before() {
        String name = "unsubscribes" + ++n;
        new JdbcTemplate(new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())).execute("CREATE DATABASE " + name);
        db = new DriverManagerDataSource(PG.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1"), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(db);
        to("1542");
        for (UUID t : List.of(a, b)) jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", t, t, t == a ? "Alpha" : "Beta", "u-" + t, t + "@example.com");
        jdbc.update("INSERT INTO mkt_campaigns (id, tenant_id, name, status) VALUES (?, ?, 'News', 'SENDING')", campaign, a);

        contact("off@x.co", false);        event("off@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30);
        contact("imported@x.co", true);    event("imported@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30); event("imported@x.co", "IMPORT_DECLARATION", "IMPORT", staff, 20);
        contact("staff@x.co", true);       event("staff@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30);    event("staff@x.co", "OPT_IN", "WEB_FORM", staff, 20);
        contact("returned@x.co", true);    event("returned@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30); event("returned@x.co", "OPT_IN", "WEB_FORM", null, 20);
        contact("left-twice@x.co", true);  event("left-twice@x.co", "OPT_IN", "WEB_FORM", null, 40);              event("left-twice@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30);
        contact("lifted@x.co", true);      event("lifted@x.co", "OPT_OUT", "EMAIL_UNSUBSCRIBE_LINK", null, 30);   entry("lifted@x.co", "UNSUBSCRIBED", 30, 10);
        contact("bounced@x.co", false);    entry("bounced@x.co", "HARD_BOUNCE", 30, 10);
        contact("stays@x.co", true);
        contact("old@x.co", true);         sent("old@x.co", "UNSUBSCRIBED", 400);
        waiting("imported@x.co"); waiting("stays@x.co"); waiting("returned@x.co");
        jdbc.update("INSERT INTO mkt_contact_preferences (tenant_id, entity_type, email, email_opted_in) VALUES (?, 'SUBSCRIBER', 'imported@x.co', TRUE)", b);
    }

    @Test @DisplayName("Every past unsubscribe is on the list, except who came back in person or was taken off it on purpose")
    void entries() {
        to("1543");
        assertEquals("imported@x.co left-twice@x.co off@x.co old@x.co staff@x.co", jdbc.queryForObject(
                "SELECT string_agg(email, ' ' ORDER BY email) FROM mkt_suppression_entries WHERE reason = 'UNSUBSCRIBED' AND lifted_at IS NULL AND source = 'UNSUBSCRIBE_BACKFILL' AND tenant_id = ?", String.class, a));
        assertEquals(0, count("SELECT count(*) FROM mkt_suppression_entries WHERE tenant_id = '" + b + "'"), "not in the other company");
        assertEquals(5, count("SELECT count(*) FROM mkt_consent_evidence WHERE event_type = 'SUPPRESSION_ADDED' AND source = 'UNSUBSCRIBE_BACKFILL'"));
        assertEquals("returned@x.co stays@x.co", jdbc.queryForObject("SELECT string_agg(to_email, ' ' ORDER BY to_email) FROM mkt_send_queue WHERE status = 'PENDING'", String.class), "waiting email");
        assertEquals(1, count("SELECT suppressed_count FROM mkt_campaigns WHERE id = '" + campaign + "'"));
        assertEquals(7, count("SELECT count(*) FROM mkt_contact_preferences WHERE email_opted_in AND tenant_id = '" + a + "'"), "no switch was changed");
    }

    @Test @DisplayName("The list for the owner is the same before and after V1543, and the second script switches off exactly these")
    void ownersList() throws IOException {
        List<Map<String, Object>> before = list();
        assertEquals(List.of("old@x.co", "imported@x.co", "staff@x.co", "left-twice@x.co"), before.stream().map(r -> r.get("email")).toList());
        assertEquals("import 1 false", before.get(1).get("how") + " " + before.get(1).get("email_waiting") + " " + before.get(1).get("blocked"));
        to("1543");
        List<Map<String, Object>> after = list();
        assertEquals(before.stream().map(r -> r.get("email")).toList(), after.stream().map(r -> r.get("email")).toList());
        assertEquals("import 0 true", after.get(1).get("how") + " " + after.get(1).get("email_waiting") + " " + after.get(1).get("blocked"));

        String script = Files.readString(DOCS.resolve("SWITCH_OFF_AFTER_APPROVAL.sql"));
        jdbc.execute(script);
        assertEquals(4, list().size(), "as it stands the script changes nothing");
        jdbc.execute(script.substring(0, script.lastIndexOf("ROLLBACK;")) + "COMMIT;");
        assertEquals(List.of(), list());
        assertEquals("lifted@x.co returned@x.co stays@x.co", jdbc.queryForObject("SELECT string_agg(email, ' ' ORDER BY email) FROM mkt_contact_preferences WHERE email_opted_in AND tenant_id = ?", String.class, a));
        assertEquals(1, count("SELECT count(*) FROM mkt_contact_preferences WHERE email_opted_in AND tenant_id = '" + b + "'"), "the other company");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void to(String version) {
        Flyway.configure().dataSource(db).locations("classpath:db/migration").outOfOrder(true).configuration(Map.of("flyway.postgresql.transactional.lock", "false"))
                .initSql("SET app.rls_bypass = 'on'").target(version).load().migrate();
    }

    private List<Map<String, Object>> list() throws IOException {
        String sql = Files.readString(DOCS.resolve("UNSUBSCRIBED_BUT_SWITCHED_ON.sql"));
        return jdbc.queryForList(sql.substring(sql.indexOf("WITH past")).trim().replaceAll(";$", ""));
    }

    private void contact(String email, boolean on) {
        jdbc.update("INSERT INTO mkt_contact_preferences (tenant_id, entity_type, email, email_opted_in, email_opted_out_at) VALUES (?, 'SUBSCRIBER', ?, ?, CASE WHEN ? THEN NULL ELSE now()::timestamp END)", a, email, on, on);
    }

    private void event(String email, String type, String source, UUID by, int daysAgo) {
        jdbc.update("INSERT INTO mkt_consent_evidence (id, tenant_id, email, event_type, source, recorded_by, created_at) VALUES (gen_random_uuid(), ?, ?, ?, ?, CAST(? AS uuid), now() - make_interval(days => ?))",
                a, email, type, source, by == null ? null : by.toString(), daysAgo);
    }

    private void entry(String email, String reason, int daysAgo, int liftedDaysAgo) {
        jdbc.update("INSERT INTO mkt_suppression_entries (id, tenant_id, email, reason, created_at, lifted_at, lift_reason) VALUES (gen_random_uuid(), ?, ?, ?, now() - make_interval(days => ?), now() - make_interval(days => ?), 'asked in writing')",
                a, email, reason, daysAgo, liftedDaysAgo);
    }

    private UUID sent(String email, String status, int daysAgo) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO mkt_campaign_contacts (id, campaign_id, tenant_id, email, status, sent_at) VALUES (?, ?, ?, ?, ?, now()::timestamp - make_interval(days => ?))", id, campaign, a, email, status, daysAgo);
        return id;
    }

    private void waiting(String email) {
        jdbc.update("INSERT INTO mkt_send_queue (campaign_id, campaign_contact_id, tenant_id, to_email, subject, html_body) VALUES (?, ?, ?, ?, 'News', 'x')", campaign, sent(email, "PENDING", 0), a, email);
    }

    private int count(String sql) { return jdbc.queryForObject(sql, Integer.class); }
}
