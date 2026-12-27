package za.co.handyflow.platform.measures.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.measures.application.MeasureDesk.Pick;
import za.co.handyflow.platform.measures.application.Reports.Report;
import za.co.handyflow.platform.measures.application.Schedules.Frequency;
import za.co.handyflow.platform.measures.application.Schedules.Schedule;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reports in the background and on a schedule, on a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ReportsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired Catalogue catalogue;
    @Autowired MeasureDesk desk;
    @Autowired Reports reports;
    @Autowired Schedules schedules;
    @Autowired DailySums sums;

    private MeasureRecords w;
    private UUID person;
    private Viewer boss;
    private Pick month;

    @BeforeEach void records() {
        jdbc.update("DELETE FROM measure_reports WHERE state IN ('WAITING', 'RUNNING')");
        jdbc.update("UPDATE measure_schedules SET active = FALSE");
        w = new MeasureRecords(jdbc);
        w.places(); w.fuel(); w.invoices(); w.people(); w.books();
        person = w.person(MeasureRecords.ALL);
        boss = w.viewer(person);
        month = new Pick(null, w.today.minusDays(29), w.today, null);
    }

    @Test @DisplayName("A short report is there at once, for every measure, and holds the records of the list")
    void short_() throws Exception {
        for (Measure m : catalogue.all()) {
            Report r = desk.report(boss, m.key, month, null);
            assertEquals("READY", r.state(), m.key + ": " + r.problem());
            assertEquals(desk.figure(boss, m.key, month).records(), r.rows(), m.key);
            String csv = file(boss, r.id());
            assertEquals(r.rows() + 1, (long) csv.split("\r\n").length, m.key);
            assertEquals(r.size(), (long) csv.getBytes(StandardCharsets.UTF_8).length, m.key);
        }
        String csv = file(boss, desk.report(boss, "invoicing.overdue", month, null).id());
        assertTrue(csv.startsWith("\uFEFFDue,Invoice,Customer,Days late,Total,Still owed\r\n"), csv);
        assertTrue(csv.contains(",\"'=Mkhize, \"\"Farm\"\"\","), "a spreadsheet must not run a name: " + csv);
        assertEquals("READY", desk.report(boss, "invoicing.overdue", month, "31 to 60 days late").state());
    }

    @Test @DisplayName("One million records: the answer comes at once, the file is made in the background, and the person is told")
    void aMillion() throws Exception {
        jdbc.update("INSERT INTO fuel_dispatches (id, tenant_id, tank_id, litres_dispensed, price_per_litre, cost_per_litre_at_sale, dispatched_at) SELECT gen_random_uuid(), ?, CASE g % 2 WHEN 0 THEN CAST(? AS uuid) ELSE CAST(? AS uuid) END, g % 60 + 1, 22.5, 19.123, CAST(? AS timestamp) - make_interval(days => g % 300) FROM generate_series(1, 1000000) g",
                w.tenant, w.tankNorth, w.tankSouth, w.at(w.today.minusDays(1)));
        jdbc.execute("ANALYZE fuel_dispatches");
        Pick year = new Pick(null, w.today.minusDays(320), w.today, null);

        long t = System.nanoTime();
        Report r = desk.report(boss, "fuel.margin", year, null);
        long asked = millis(t);
        assertEquals("WAITING", r.state());
        assertTrue(asked < 4_000, "asking took " + asked + " ms");

        // The page itself, once the sums are there.
        sums.keep(w.id(), catalogue.known("fuel.margin"), true);
        t = System.nanoTime();
        Figures.Figure f = desk.figure(boss, "fuel.margin", year);
        long figure = millis(t);
        assertEquals(Figures.State.VALUE, f.state());
        assertEquals(1_000_010, f.records());   // and six deliveries and four dispatches with a price and a cost
        assertTrue(figure < 2_000, "the figure took " + figure + " ms");
        t = System.nanoTime();
        assertEquals(50, desk.records(boss, "fuel.margin", year, null, za.co.handyflow.platform.shared.ListRequest.FIRST).items().size());
        long list = millis(t);
        assertTrue(list < 4_000, "the first page took " + list + " ms");

        t = System.nanoTime();
        assertTrue(reports.makeOne());
        long made = millis(t);
        Report ready = reports.one(boss, r.id());
        assertEquals("READY", ready.state(), ready.problem());
        assertEquals(1_000_010L, ready.rows());
        long[] lines = {0};
        reports.open(link(boss, r.id())).to(reports.store(), new OutputStream() {
            @Override public void write(int b) { if (b == '\n') lines[0]++; }
            @Override public void write(byte[] b, int off, int len) { for (int i = off; i < off + len; i++) if (b[i] == '\n') lines[0]++; }
        });
        assertEquals(1_000_011, lines[0]);
        assertEquals(1, notices("MEASURE_REPORT_READY"));
        System.out.println("One million records: asked in " + asked + " ms, figure in " + figure + " ms, first page in " + list + " ms, file of " + ready.size() / 1_000_000 + " MB made in " + made + " ms");
        assertFalse(reports.makeOne(), "nothing is left to make");
    }

    @Test @DisplayName("Somebody with one branch gets a file with that branch; and when the branch changes, the old file is not given out")
    void oneBranch() throws Exception {
        UUID user = w.person(MeasureRecords.ALL, w.unitA);
        Viewer durban = w.viewer(user);
        Report r = desk.report(durban, "invoicing.sales", month, null);
        String csv = file(durban, r.id());
        assertTrue(csv.contains("Durban"));
        assertFalse(csv.contains("Pretoria"));
        assertFalse(csv.contains("Main"));
        assertRefused("NOT_FOR_BRANCH", () -> desk.report(durban, "accounting.profit", month, null));
        assertRefused("NOT_FOUND", () -> desk.report(durban, "invoicing.sales", new Pick(null, month.from(), month.to(), w.unitB), null));
        String link = link(durban, r.id());
        jdbc.update("UPDATE assignment_scopes SET org_unit_id = ? WHERE org_unit_id = ? AND tenant_id = ?", w.unitB, w.unitA, w.tenant);
        assertRefused("LINK_EXPIRED", () -> reports.open(link));
    }

    @Test @DisplayName("A report belongs to one person; the link lives five minutes and stops when the right goes")
    void whose() throws Exception {
        Report r = desk.report(boss, "invoicing.overdue", month, null);
        Viewer colleague = w.viewer(w.person(MeasureRecords.ALL));
        MeasureRecords o = new MeasureRecords(jdbc);
        Viewer other = o.viewer(o.person(MeasureRecords.ALL));
        for (Viewer v : List.of(colleague, other)) {
            assertRefused("NOT_FOUND", () -> reports.one(v, r.id()));
            assertRefused("NOT_FOUND", () -> reports.link(v, r.id()));
            assertRefused("NOT_FOUND", () -> reports.remove(v, r.id()));
            assertEquals(0, reports.list(v).size());
        }
        String link = link(boss, r.id());
        assertNotNull(reports.open(link));
        jdbc.update("UPDATE measure_reports SET link_until = now() - interval '1 second' WHERE id = ?", r.id());
        assertRefused("LINK_EXPIRED", () -> reports.open(link));
        String second = link(boss, r.id());
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", person);
        assertRefused("LINK_EXPIRED", () -> reports.open(second));
        jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", person);
        assertNotNull(reports.open(second));
        jdbc.update("DELETE FROM role_permissions WHERE role_id = (SELECT role_id FROM role_assignments WHERE membership_id = ?)", person);
        assertRefused("LINK_EXPIRED", () -> reports.open(second));
        assertThrows(RuntimeException.class, () -> reports.link(w.viewer(person), r.id()));

        jdbc.update("UPDATE measure_reports SET expires_at = now() WHERE id = ?", r.id());
        reports.removeOldNow();
        assertEquals("EXPIRED", reports.one(boss, r.id()).state());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_report_parts WHERE report_id = ?", Integer.class, r.id()));
    }

    @Test @DisplayName("Most three at a time; the right is asked for again when the file is made")
    void waiting() {
        for (int i = 0; i < 3; i++) reports.write(w.id(), person, null, catalogue.known("invoicing.overdue"), wanted("invoicing.overdue"));
        assertRefused("LIMIT_REACHED", () -> desk.report(boss, "invoicing.overdue", month, null));
        assertTrue(reports.makeOne());
        jdbc.update("DELETE FROM role_permissions WHERE role_id = (SELECT role_id FROM role_assignments WHERE membership_id = ?)", person);
        assertTrue(reports.makeOne());
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", person);
        assertTrue(reports.makeOne());
        assertEquals(List.of("READY", "REFUSED", "REFUSED"), reports.list(boss).stream().map(Report::state).sorted().toList());
        assertEquals(1, notices("MEASURE_REPORT_READY"));
    }

    // ── Schedules ───────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("Each person on a schedule gets a file of their own, and only while they have the right")
    void schedule() throws Exception {
        UUID chiefId = w.person(plus(MeasureRecords.ALL, "SETTINGS_MANAGE")), durbanId = w.person(Set.of("INVOICE_READ"), w.unitA), leaves = w.person(Set.of("INVOICE_READ")), loses = w.person(Set.of("INVOICE_READ"));
        Viewer chief = w.viewer(chiefId);
        Schedule s = schedules.add(chief, new Schedules.Save("Overdue on Monday", "invoicing.overdue", "THIS_MONTH", null, Frequency.WEEKLY, 1, true, List.of(chiefId, durbanId, leaves, loses)));
        assertEquals(1, s.nextRun().getDayOfWeek().getValue());
        assertTrue(s.nextRun().isAfter(w.today));
        run(s.id());
        assertEquals(List.of("SENT", "SENT", "SENT", "SENT"), results(chief, s.id()));
        assertEquals(4, made());
        assertEquals(4, notices("MEASURE_REPORT_READY"));
        assertEquals(6L, reports.list(chief).get(0).rows());
        assertEquals(2L, reports.list(w.viewer(durbanId)).get(0).rows(), "their own branch");
        assertTrue(schedules.one(chief, s.id()).nextRun().isAfter(w.today));

        jdbc.update("DELETE FROM role_permissions WHERE role_id = (SELECT role_id FROM role_assignments WHERE membership_id = ?)", loses);
        jdbc.update("UPDATE users SET ends_at = now() - interval '1 minute' WHERE id = ?", leaves);
        run(s.id());
        assertEquals(List.of("NOT_ACTIVE", "NO_RIGHT", "SENT", "SENT"), results(chief, s.id()));
        assertEquals(2, made());
        // Taken away between the run and the making: the report is refused.
        run(s.id());
        jdbc.update("DELETE FROM role_permissions WHERE role_id = (SELECT role_id FROM role_assignments WHERE membership_id = ?)", durbanId);
        made();
        assertEquals("REFUSED", reports.list(w.viewer(durbanId)).get(0).state());
        // Given back: it comes again.
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT a.role_id, p.id FROM role_assignments a, permissions p WHERE a.membership_id = ? AND p.name = 'INVOICE_READ'", durbanId);
        run(s.id());
        made();
        assertEquals("READY", reports.list(w.viewer(durbanId)).get(0).state());

        jdbc.update("UPDATE measure_schedules SET active = FALSE WHERE id = ?", s.id());
        run(s.id());
        assertEquals(0, made());
    }

    @Test @DisplayName("Everybody can make a schedule for themselves; sending to others needs the right to manage the settings")
    void whoMaySchedule() {
        UUID clerkId = w.person(Set.of("INVOICE_READ")), chiefId = w.person(plus(MeasureRecords.ALL, "SETTINGS_MANAGE"));
        Viewer clerk = w.viewer(clerkId), chief = w.viewer(chiefId);
        Schedule mine = schedules.add(clerk, save("invoicing.sales", null));
        assertEquals(List.of(clerkId), mine.people().stream().map(Schedules.Person::id).toList());
        assertThrows(RuntimeException.class, () -> schedules.add(clerk, save("invoicing.sales", List.of(chiefId))));
        assertThrows(RuntimeException.class, () -> schedules.add(clerk, save("fuel.margin", null)));
        assertRefused("VALIDATION_FAILED", () -> schedules.add(chief, save("fuel.margin", List.of(clerkId))));
        assertRefused("VALIDATION_FAILED", () -> schedules.add(clerk, new Schedules.Save(" ", "invoicing.sales", "LAST_MONTH", null, Frequency.MONTHLY, 1, true, null)));
        assertRefused("VALIDATION_FAILED", () -> schedules.add(clerk, new Schedules.Save("x", "invoicing.sales", "LAST_MONTH", null, Frequency.MONTHLY, 31, true, null)));
        assertTrue(schedules.candidates(chief, "fuel.margin").stream().noneMatch(p -> p.id().equals(clerkId)));

        MeasureRecords o = new MeasureRecords(jdbc);
        UUID stranger = o.person(plus(MeasureRecords.ALL, "SETTINGS_MANAGE"));
        assertRefused("NOT_FOUND", () -> schedules.add(chief, save("invoicing.sales", List.of(stranger))));
        assertRefused("NOT_FOUND", () -> schedules.change(o.viewer(stranger), mine.id(), save("invoicing.sales", null)));
        assertRefused("NOT_FOUND", () -> schedules.remove(boss, mine.id()));

        Schedule sent = schedules.add(chief, save("invoicing.sales", List.of(clerkId)));
        assertThrows(RuntimeException.class, () -> schedules.change(clerk, sent.id(), save("invoicing.sales", null)));
        schedules.leave(clerk, sent.id());
        assertRefused("NOT_FOUND", () -> schedules.one(clerk, sent.id()));
        schedules.remove(chief, mine.id());
        assertEquals(0, schedules.list(clerk).size());
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private static long millis(long since) { return (System.nanoTime() - since) / 1_000_000; }

    private Schedules.Save save(String measure, List<UUID> people) { return new Schedules.Save("Sales", measure, "LAST_MONTH", null, Frequency.MONTHLY, 2, true, people); }

    private static Set<String> plus(Set<String> rights, String one) { Set<String> s = new java.util.HashSet<>(rights); s.add(one); return s; }

    private Reports.Wanted wanted(String key) { return new Reports.Wanted(key, month.from(), month.to(), "", null, null); }

    /** As if it were the day of the schedule, and after five in the morning. */
    private void run(UUID schedule) {
        LocalDate today = w.today;
        jdbc.update("UPDATE measure_schedules SET next_run_on = ? WHERE id = ?", today.minusDays(2), schedule);
        // Before five the job waits; Kiritimati is on the same instant always later in its day than that when South Africa is not.
        int hour = java.time.LocalTime.now(java.time.ZoneId.of("Africa/Johannesburg")).getHour();
        if (hour < Schedules.FROM_HOUR) jdbc.update("UPDATE tenants SET time_zone = 'Pacific/Kiritimati' WHERE id = ?", w.tenant);
        schedules.runNow();
    }

    private List<String> results(Viewer who, UUID id) { return schedules.one(who, id).people().stream().map(p -> String.valueOf(p.lastResult())).sorted().toList(); }

    private int made() { int n = 0; while (reports.makeOne()) n++; return n; }

    private int notices(String type) { return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE tenant_id = ? AND type = ?", Integer.class, w.tenant, type); }

    private String link(Viewer who, UUID id) { return reports.link(who, id).substring("/api/v1/public/measure-reports/".length()); }

    private String file(Viewer who, UUID id) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        reports.open(link(who, id)).to(reports.store(), out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void assertRefused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }
}
