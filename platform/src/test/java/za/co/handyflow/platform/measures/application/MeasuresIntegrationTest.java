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
import za.co.handyflow.platform.accounting.application.internal.BudgetService;
import za.co.handyflow.platform.accounting.application.internal.CashForecastRules;
import za.co.handyflow.platform.accounting.application.internal.CashForecastService;
import za.co.handyflow.platform.hr.application.internal.ReportService;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsService;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportService;
import za.co.handyflow.platform.measures.application.Figures.Figure;
import za.co.handyflow.platform.measures.application.Figures.State;
import za.co.handyflow.platform.measures.application.MeasureDesk.Pick;
import za.co.handyflow.platform.measures.application.Records.Line;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.Measure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every measure against its own list and against the report of its module, on a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MeasuresIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired Catalogue catalogue;
    @Autowired MeasureDesk desk;
    @Autowired HomePages pages;
    @Autowired DailySums sums;
    @Autowired DebtorsService debtors;
    @Autowired SalesReportService sales;
    @Autowired ReportService hr;
    @Autowired BudgetService budgets;
    @Autowired CashForecastService forecast;

    /** What is added up in the list to get the figure; divided by the second for an average. */
    private static final Map<String, String[]> ADDS = Map.ofEntries(Map.entry("fuel.margin", new String[]{"margin", "litres"}), Map.entry("fuel.loss-gain", new String[]{"difference"}), Map.entry("hr.payroll-cost", new String[]{"cost"}), Map.entry("hr.absence", new String[]{"days"}),
            Map.entry("hr.emp201-due", new String[]{"payable"}), Map.entry("invoicing.overdue", new String[]{"balance"}), Map.entry("invoicing.sales", new String[]{"amount"}), Map.entry("invoicing.quotes-waiting", new String[]{"amount"}), Map.entry("invoicing.days-to-pay", new String[]{"days", ""}),
            Map.entry("invoicing.given-back", new String[]{"amount"}), Map.entry("accounting.debtor-age", new String[]{"balance"}), Map.entry("accounting.profit", new String[]{"amount"}), Map.entry("accounting.vat-due", new String[]{"amount"}));
    private static final Map<String, String> SMALLEST = Map.of("fuel.days-of-cover", "cover", "accounting.cash-forecast", "closing");

    private MeasureRecords w;
    private Viewer boss;
    private Pick month;

    @BeforeEach void records() {
        w = new MeasureRecords(jdbc);
        w.places(); w.fuel(); w.invoices(); w.people(); w.books();
        boss = w.viewer(w.person(MeasureRecords.ALL));
        month = new Pick(null, w.today.minusDays(29), w.today, null);
    }

    // ── The figure and its list ─────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("All 24 measures say what they ask, where it comes from, how it is counted and whom they cover")
    void definitions() {
        assertEquals(24, catalogue.all().size());
        for (String module : List.of("fuel", "hr", "invoicing", "accounting")) {
            List<Measure> of = catalogue.all().stream().filter(m -> m.module.equals(module)).toList();
            assertEquals(6, of.size(), module);
            assertEquals(4, of.stream().map(Measure::kind).distinct().count(), module + " has one of each kind");
        }
        for (Measure m : catalogue.all()) {
            assertEquals(List.of(), m.problems(), m.key);
            for (Set<String> any : m.rights()) for (String r : any) assertFalse(jdbc.queryForList("SELECT 1 FROM permissions WHERE name = ? AND module_key IS NOT NULL", Integer.class, r).isEmpty(), "no such right: " + r);
        }
        assertEquals(24, desk.available(boss).size());
    }

    @Test @DisplayName("Each measure is the sum of the list behind it, for the company and for one branch")
    void agreesWithItsList() {
        for (UUID unit : new UUID[]{null, w.unitNorth, w.unitA}) for (Measure m : catalogue.all()) {
            Pick pick = new Pick(null, month.from(), month.to(), unit);
            Figure f = desk.figure(boss, m.key, pick);
            List<Line> list = everything(boss, m.key, pick, null);
            if (f.state() == State.NOT_FOR_BRANCH) { assertNotNull(unit); assertEquals(0, list.size()); continue; }
            if (unit == null) { assertEquals(State.VALUE, f.state(), m.key + ": " + f.note()); assertTrue(!list.isEmpty(), m.key); }
            if (f.state() == State.NO_DATA) { assertEquals(0, list.size(), m.key); continue; }
            assertEquals(f.value(), figureOf(m, list, pick), m.key);
            assertEquals(f.records(), (long) list.size(), m.key);
            for (Figures.Part p : f.parts()) assertEquals(p.records(), (long) everything(boss, m.key, pick, p.name()).size(), m.key + " " + p.name());
            if (m.partName() != null) assertEquals(f.records(), f.parts().stream().mapToLong(Figures.Part::records).sum(), m.key);
        }
    }

    @Test @DisplayName("Each is the figure of the module's own report")
    void agreesWithTheReports() {
        var owed = debtors.report(w.id());
        assertEquals(owed.totals().total(), new BigDecimal(value("accounting.debtor-age")));
        assertEquals(owed.totals().overdue(), new BigDecimal(value("invoicing.overdue")));
        assertEquals(sales.report(w.id(), month.from(), month.to(), SalesReportRules.GroupBy.MONTH).totals().net(), new BigDecimal(value("invoicing.sales")));

        Set<String> held = boss.held();
        var workforce = hr.workforce(w.id(), month.from(), month.to(), held);
        assertEquals(workforce.turnoverPercent(), new BigDecimal(value("hr.turnover")));
        assertEquals(0, hr.time(w.id(), month.from(), month.to(), held, boss.person()).sickDays().compareTo(new BigDecimal(value("hr.absence"))));
        assertEquals(hr.time(w.id(), month.from(), month.to(), held, boss.person()).leavePending(), Long.parseLong(value("hr.leave-waiting")));
        assertEquals(0, hr.payroll(w.id(), month.from(), month.to(), held).totals().employerCost().compareTo(new BigDecimal(value("hr.payroll-cost"))));

        assertEquals(forecast.forecast(w.id(), CashForecastRules.Assumptions.defaults(), null).lowest().setScale(2, RoundingMode.HALF_UP), new BigDecimal(value("accounting.cash-forecast")));
        UUID budget = jdbc.queryForObject("SELECT id FROM acc_budgets WHERE tenant_id = ?", UUID.class, w.tenant);
        var against = budgets.vsActual(w.id(), budget, w.today);
        Figure profit = desk.figure(boss, "accounting.profit", new Pick(null, w.today.withDayOfMonth(1).minusMonths(3), w.today, null));
        assertEquals(0, against.actualNet().compareTo(new BigDecimal(profit.value())));
        assertEquals(0, against.budgetNet().compareTo(new BigDecimal(profit.target())));
        assertEquals("475.00", value("accounting.vat-due"), "five sales of 150 less five times 60, and 25 that was open before");
    }

    @Test @DisplayName("The figures for these records, worked out by hand")
    void byHand() {
        assertEquals("3", value("fuel.loads-late"));
        assertEquals("6.0", value("fuel.days-of-cover"));   // 2 000 litres, 300 a day
        assertEquals("-27.8", value("fuel.loss-gain"));     // three times -12.5 and three times 3.25 = -27.75
        assertEquals("4", value("fuel.unexplained-variance"));
        assertEquals("3", value("fuel.permits-expiring"));
        assertEquals("2", value("hr.work-permits-expiring"));
        assertEquals("360.40", value("hr.emp201-due"));
        assertEquals("900.00", value("invoicing.quotes-waiting"));
        assertEquals("5", value("accounting.bank-unmatched"));
        assertEquals("7", value("invoicing.approvals-waiting"));
        assertEquals("210.00", value("invoicing.given-back"));
        assertEquals("71.0", value("invoicing.days-to-pay"));
        assertEquals("167061.44", value("hr.payroll-cost"));   // eight times 20 882.68
    }

    // ── Branches ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("Somebody with one branch sees that branch, in every figure, group and list")
    void branches() {
        Viewer north = w.viewer(w.person(MeasureRecords.ALL, w.unitNorth, w.unitA));
        for (Measure m : catalogue.all()) {
            Figure mine = desk.figure(north, m.key, month);
            List<Line> list = everything(north, m.key, month, null);
            if (m.scope() == Measure.Scope.WHOLE_COMPANY) { assertEquals(State.NOT_FOR_BRANCH, mine.state(), m.key); assertEquals(0, list.size(), m.key); assertNull(mine.value()); continue; }
            Set<String> allowed = ids(m.key, new Pick(null, month.from(), month.to(), m.scope() == Measure.Scope.DEPOT ? w.unitNorth : w.unitA));
            assertEquals(allowed, new HashSet<>(list.stream().map(Line::id).toList()), m.key);
            assertTrue(allowed.size() < ids(m.key, month).size(), m.key + " has records elsewhere");
            assertEquals(desk.figure(boss, m.key, new Pick(null, month.from(), month.to(), m.scope() == Measure.Scope.DEPOT ? w.unitNorth : w.unitA)).value(), mine.value(), m.key);
            // Asking for the other branch by name gives nothing of it.
            UUID elsewhere = m.scope() == Measure.Scope.DEPOT ? w.unitSouth : w.unitB;
            assertRefused("NOT_FOUND", () -> desk.figure(north, m.key, new Pick(null, month.from(), month.to(), elsewhere)));
            assertRefused("NOT_FOUND", () -> desk.records(north, m.key, new Pick(null, month.from(), month.to(), elsewhere), null, ListRequest.FIRST));
        }
        assertEquals(Set.of(w.unitNorth, w.unitA), new HashSet<>(desk.units(north).stream().map(Catalogue.Unit::id).toList()));
        assertRefused("NOT_FOUND", () -> desk.home(north, null, w.unitSouth));
        assertTrue(desk.home(north, null, null).figures().stream().allMatch(f -> f.state() != State.NOT_FOR_BRANCH), "a home page does not start with tiles that say no");
        // Limited to a place without any record: none, and not the whole company.
        UUID empty = w.unit(w.insert("fuel_depots", "name, code", "East", "E"));
        Viewer east = w.viewer(w.person(MeasureRecords.ALL, empty));
        assertEquals(State.NO_DATA, desk.figure(east, "fuel.loads-late", month).state());
        assertEquals(State.NO_DATA, desk.figure(east, "invoicing.sales", month).state());
    }

    @Test @DisplayName("Another company's records, units and rights do not count")
    void otherCompany() {
        MeasureRecords o = new MeasureRecords(jdbc);
        o.places(); o.fuel();
        Viewer other = o.viewer(o.person(MeasureRecords.ALL));
        assertEquals("3", desk.figure(boss, "fuel.loads-late", month).value());
        assertRefused("NOT_FOUND", () -> desk.figure(other, "fuel.loads-late", new Pick(null, null, null, w.unitNorth)));
        assertEquals(State.NO_DATA, desk.figure(other, "invoicing.sales", month).state());
    }

    @Test @DisplayName("A right for each measure; names and pay need more")
    void rights() {
        Viewer clerk = w.viewer(w.person(Set.of("INVOICE_READ")));
        assertEquals(6, desk.available(clerk).size());
        assertThrows(RuntimeException.class, () -> desk.figure(clerk, "fuel.margin", month));
        assertThrows(RuntimeException.class, () -> desk.records(clerk, "hr.absence", month, null, ListRequest.FIRST));
        assertRefused("NOT_FOUND", () -> desk.figure(clerk, "fuel.nothing", month));
        Viewer reader = w.viewer(w.person(Set.of("HR_REPORT_READ")));
        assertThrows(RuntimeException.class, () -> desk.figure(reader, "hr.payroll-cost", month));
        assertFalse(everything(reader, "hr.absence", month, null).get(0).values().containsKey("person"), "names are for people who may see every employee");
        assertTrue(everything(boss, "hr.absence", month, null).get(0).values().containsKey("person"));
        Viewer support = new Viewer(w.id(), null, MeasureRecords.ALL);
        assertTrue(desk.available(support).stream().noneMatch(m -> m.module.equals("hr")), "support sees no pay and no sick leave");
    }

    // ── Nothing recorded ────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("A company without records gets no figure at all, and never a zero")
    void nothingRecorded() {
        MeasureRecords empty = new MeasureRecords(jdbc);
        Viewer who = empty.viewer(empty.person(MeasureRecords.ALL));
        for (Measure m : catalogue.all()) {
            Figure f = desk.figure(who, m.key, new Pick("THIS_MONTH", null, null, null));
            assertEquals(State.NO_DATA, f.state(), m.key);
            assertNull(f.value(), m.key);
            assertTrue(f.note().startsWith("No data yet"), m.key + ": " + f.note());
        }
    }

    @Test @DisplayName("Zero is shown when there was something to count and it came to nothing")
    void realZero() {
        jdbc.update("UPDATE fuel_deliveries SET status = 'DELIVERED' WHERE tenant_id = ? AND status IN ('SCHEDULED', 'IN_TRANSIT')", w.tenant);
        jdbc.update("UPDATE acc_bank_transactions SET reconciled = TRUE WHERE tenant_id = ?", w.tenant);
        jdbc.update("DELETE FROM hr_leave_requests WHERE tenant_id = ? AND status = 'PENDING'", w.tenant);
        for (String k : List.of("fuel.loads-late", "accounting.bank-unmatched", "hr.leave-waiting")) {
            Figure f = desk.figure(boss, k, month);
            assertEquals(State.VALUE, f.state(), k);
            assertEquals("0", f.value(), k);
        }
        // Nobody dipped a tank in that week, so whether fuel was lost is not known. That is not zero either.
        assertEquals(State.NO_DATA, desk.figure(boss, "fuel.loss-gain", new Pick(null, w.today.minusDays(200), w.today.minusDays(190), null)).state());
        // Turnover: people were there and none of them left.
        assertEquals("0.0", desk.figure(boss, "hr.turnover", new Pick(null, w.today.minusDays(200), w.today.minusDays(190), null)).value());
    }

    @Test @DisplayName("The period before is shown when something was recorded then, and is empty otherwise")
    void previous() {
        Figure f = desk.figure(boss, "invoicing.sales", month);
        assertEquals(sales.report(w.id(), w.today.minusDays(59), w.today.minusDays(30), SalesReportRules.GroupBy.MONTH).totals().net(), new BigDecimal(f.previous()));
        assertEquals("the 30 days before", f.comparison());
        assertNull(desk.figure(boss, "hr.payroll-cost", month).previous());
        assertNull(desk.figure(boss, "hr.payroll-cost", month).comparison());
    }

    // ── Pages of a list ─────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("Overdue lists begin with the oldest, others with the newest; a page starts where the last one ended")
    void pagesOfAList() {
        List<LocalDate> late = everything(boss, "invoicing.overdue", month, null).stream().map(Line::day).toList();
        assertEquals(late.stream().sorted().toList(), late);
        List<LocalDate> sold = everything(boss, "invoicing.sales", month, null).stream().map(Line::day).toList();
        assertEquals(sold.stream().sorted(java.util.Comparator.reverseOrder()).toList(), sold);
        assertRefused("VALIDATION_FAILED", () -> desk.records(boss, "invoicing.sales", month, null, new ListRequest(null, null, 5, "nonsense", null)));
        assertRefused("VALIDATION_FAILED", () -> desk.figure(boss, "invoicing.sales", new Pick(null, w.today, w.today.minusDays(1), null)));
        assertRefused("VALIDATION_FAILED", () -> desk.figure(boss, "invoicing.sales", new Pick("NEXT_YEAR", null, null, null)));
    }

    // ── Daily sums ──────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("With daily sums the figure is the same, also right after a record is added, changed, moved or removed")
    void dailySums() {
        List<Measure> heavy = catalogue.all().stream().filter(Measure::isHeavy).toList();
        assertEquals(Set.of("fuel.margin", "invoicing.sales", "accounting.profit", "accounting.vat-due"), new HashSet<>(heavy.stream().map(m -> m.key).toList()));
        many();
        for (Measure m : heavy) sums.keep(w.id(), m, true);
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM measure_ranges WHERE tenant_id = ?", Integer.class, w.tenant));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_touched WHERE tenant_id = ?", Integer.class, w.tenant));
        same("built");
        // They are used: a wrong sum shows.
        jdbc.update("UPDATE measure_daily SET a = a + 1000 WHERE tenant_id = ? AND measure_key = 'invoicing.sales' AND day = ?", w.tenant, w.today.minusDays(3));
        assertFalse(value("invoicing.sales").equals(live("invoicing.sales")));
        jdbc.update("UPDATE measure_daily SET a = a - 1000 WHERE tenant_id = ? AND measure_key = 'invoicing.sales' AND day = ?", w.tenant, w.today.minusDays(3));

        UUID inv = w.insert("invoices", "invoice_number, status, subtotal, vat_total, total, issued_at, branch_id", "NEW", "ISSUED", MeasureRecords.bd("77.70"), MeasureRecords.bd("0"), MeasureRecords.bd("77.70"), w.at(w.today.minusDays(9)), w.branchA);
        same("added");
        jdbc.update("UPDATE invoices SET issued_at = ? WHERE id = ?", w.at(w.today.minusDays(12)), inv); same("moved to another day");
        jdbc.update("UPDATE invoices SET branch_id = ? WHERE id = ?", w.branchB, inv); same("moved to another branch");
        w.insert("credit_notes", "invoice_id, credit_note_number, subtotal, vat_total, total, status, issued_at", inv, "CN-N", MeasureRecords.bd("7"), MeasureRecords.bd("0"), MeasureRecords.bd("7"), "ISSUED", w.at(w.today.minusDays(8))); same("credited");
        jdbc.update("UPDATE invoices SET branch_id = ? WHERE id = ?", w.branchA, inv); same("the credit note moves with its invoice");
        jdbc.update("UPDATE invoices SET status = 'CANCELLED' WHERE id = ?", inv); same("cancelled");
        jdbc.update("UPDATE inv_branch SET name = 'eThekwini' WHERE id = ?", w.branchA); same("a branch has another name");
        assertTrue(desk.figure(boss, "invoicing.sales", month).parts().stream().anyMatch(p -> p.name().equals("eThekwini")));
        jdbc.update("UPDATE fuel_dispatches SET price_per_litre = 25 WHERE tenant_id = ? AND litres_dispensed = 150.25", w.tenant); same("another price");
        jdbc.update("DELETE FROM fuel_dispatches WHERE tenant_id = ? AND litres_dispensed = 150.25", w.tenant); same("dispatches removed");
        jdbc.update("UPDATE fuel_tanks SET depot_id = ? WHERE id = ?", w.south, w.tankNorth); same("a tank moved to another depot");
        jdbc.update("UPDATE fuel_tanks SET depot_id = ? WHERE id = ?", w.north, w.tankNorth);
        jdbc.update("UPDATE acc_journal_lines SET credit_amount = credit_amount + 5 WHERE tenant_id = ? AND account_id = ? AND credit_amount = 1000", w.tenant, w.sales); same("lines changed");
        jdbc.update("UPDATE acc_journal_entries SET status = 'DRAFT' WHERE tenant_id = ? AND entry_number = 'J1'", w.tenant); same("an entry is a draft again");
        jdbc.update("UPDATE acc_accounts SET opening_balance = 99 WHERE id = ?", w.vatIn); same("another opening balance");
        jdbc.update("UPDATE acc_accounts SET account_type = 'EXPENSE' WHERE id = ?", w.vatIn); same("another kind of account");
        jdbc.update("UPDATE tenants SET time_zone = 'Pacific/Auckland' WHERE id = ?", w.tenant);
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM measure_touched WHERE tenant_id = ? AND day IS NULL", Integer.class, w.tenant) >= 4);
        jdbc.update("UPDATE tenants SET time_zone = 'Africa/Johannesburg' WHERE id = ?", w.tenant);

        for (Measure m : heavy) sums.keep(w.id(), m, false);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_touched WHERE tenant_id = ?", Integer.class, w.tenant));
        same("made again");
        // A change that no measure uses marks nothing.
        jdbc.update("UPDATE invoices SET notes = 'x' WHERE tenant_id = ?", w.tenant);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_touched WHERE tenant_id = ?", Integer.class, w.tenant));
        // The next night the day in between is added.
        jdbc.update("UPDATE measure_ranges SET to_day = to_day - 6 WHERE tenant_id = ?", w.tenant);
        jdbc.update("DELETE FROM measure_daily WHERE tenant_id = ? AND day > ?", w.tenant, w.today.minusDays(7));
        same("the job did not run for some days");
        for (Measure m : heavy) sums.keep(w.id(), m, true);
        same("and caught up");
        assertEquals(w.today.minusDays(1), jdbc.queryForObject("SELECT min(to_day) FROM measure_ranges WHERE tenant_id = ?", LocalDate.class, w.tenant));
    }

    @Test @DisplayName("A company with few records gets no sums, and its marks do not pile up")
    void fewRecords() {
        for (Measure m : catalogue.all()) if (m.isHeavy()) sums.keep(w.id(), m, true);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_ranges WHERE tenant_id = ?", Integer.class, w.tenant));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM measure_touched WHERE tenant_id = ?", Integer.class, w.tenant));
    }

    // ── The home page ───────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("The own page comes before that of the role, and that before the usual one; what somebody may not see is not on it")
    void homePage() {
        UUID user = w.person(Set.of("INVOICE_READ"));
        UUID role = jdbc.queryForObject("SELECT role_id FROM role_assignments WHERE membership_id = ?", UUID.class, user);
        Viewer clerk = w.viewer(user);
        MeasureDesk.Page p = desk.home(clerk, null, null);
        assertEquals(HomePages.From.STANDARD, p.layout().from());
        assertEquals(6, p.figures().size());
        assertEquals("invoicing.overdue", p.figures().get(0).key());
        assertEquals(6, desk.home(boss, null, null).figures().size());

        pages.saveRole(boss, role, List.of("invoicing.sales", "invoicing.overdue"));
        assertEquals(List.of("invoicing.sales", "invoicing.overdue"), desk.home(clerk, null, null).layout().tiles());
        assertEquals(HomePages.From.ROLE, desk.home(clerk, null, null).layout().from());
        assertRefused("VALIDATION_FAILED", () -> pages.saveRole(boss, role, List.of("fuel.margin")));
        // A second role with a page of its own: the first tile of each comes first.
        UUID second = w.give(user, Set.of("FUEL_READ"));
        pages.saveRole(boss, second, List.of("fuel.loads-late"));
        assertEquals(Set.of("fuel.loads-late", "invoicing.sales"), new HashSet<>(desk.home(w.viewer(user), null, null).layout().tiles().subList(0, 2)));

        pages.save(clerk, List.of("invoicing.days-to-pay"));
        assertEquals(HomePages.From.OWN, desk.home(clerk, null, null).layout().from());
        pages.saveRole(boss, role, List.of("invoicing.overdue"));
        assertEquals(List.of("invoicing.days-to-pay"), desk.home(clerk, null, null).layout().tiles(), "an administrator does not change what somebody arranged");
        assertThrows(RuntimeException.class, () -> pages.save(clerk, List.of("fuel.margin")));
        assertRefused("VALIDATION_FAILED", () -> pages.save(clerk, List.of("invoicing.sales", "invoicing.sales")));
        assertRefused("VALIDATION_FAILED", () -> pages.save(boss, desk.available(boss).stream().limit(7).map(m -> m.key).toList()));
        // The right goes, and so does the tile. An empty page stays an empty page.
        jdbc.update("DELETE FROM role_permissions WHERE role_id = ?", role);
        assertEquals(List.of(), desk.home(w.viewer(user), null, null).figures());
        pages.forget(clerk);
        assertEquals(HomePages.From.ROLE, desk.home(w.viewer(user), null, null).layout().from());

        MeasureRecords o = new MeasureRecords(jdbc);
        Viewer other = o.viewer(o.person(MeasureRecords.ALL));
        assertRefused("NOT_FOUND", () -> pages.saveRole(other, role, List.of()));
        assertTrue(pages.roles(other).stream().noneMatch(r -> r.roleId().equals(role)));
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Enough of everything that sums are worth it. */
    private void many() {
        jdbc.update("INSERT INTO invoices (id, tenant_id, invoice_number, status, subtotal, vat_total, total, issued_at, branch_id) SELECT gen_random_uuid(), ?, 'M' || g, 'ISSUED', g % 97 + 0.35, 0, g % 97 + 0.35, CAST(? AS timestamp) - make_interval(days => g % 300), CASE g % 3 WHEN 0 THEN CAST(? AS uuid) WHEN 1 THEN CAST(? AS uuid) END FROM generate_series(1, 6000) g", w.tenant, w.at(w.today), w.branchA, w.branchB);
        jdbc.update("INSERT INTO fuel_dispatches (id, tenant_id, tank_id, litres_dispensed, price_per_litre, cost_per_litre_at_sale, dispatched_at) SELECT gen_random_uuid(), ?, CASE g % 2 WHEN 0 THEN CAST(? AS uuid) ELSE CAST(? AS uuid) END, g % 60 + 1, 22.5, 19.123, CAST(? AS timestamp) - make_interval(days => g % 300) FROM generate_series(1, 6000) g", w.tenant, w.tankNorth, w.tankSouth, w.at(w.today));
        jdbc.update("INSERT INTO acc_journal_entries (id, tenant_id, entry_number, entry_date, description, status) SELECT gen_random_uuid(), ?, 'M' || g, CAST(? AS date) - g % 300, 'x', 'POSTED' FROM generate_series(1, 6000) g", w.tenant, w.today);
        jdbc.update("INSERT INTO acc_journal_lines (id, tenant_id, journal_entry_id, account_id, debit_amount, credit_amount) SELECT gen_random_uuid(), e.tenant_id, e.id, CAST(a AS uuid), 0, 3.3 FROM acc_journal_entries e CROSS JOIN unnest(ARRAY[CAST(? AS text), CAST(? AS text)]) a WHERE e.tenant_id = ? AND e.entry_number LIKE 'M%'", w.sales, w.vatOut, w.tenant);
    }

    private void same(String when) {
        for (String k : List.of("fuel.margin", "invoicing.sales", "accounting.profit", "accounting.vat-due")) {
            assertEquals(live(k), value(k), k + ", " + when);
            Pick unit = new Pick(null, month.from(), month.to(), k.startsWith("fuel") ? w.unitNorth : w.unitA);
            if (k.startsWith("accounting")) continue;
            List<Line> there = everything(boss, k, unit, null);
            assertEquals(there.isEmpty() ? null : figureOf(catalogue.known(k), there, unit), desk.figure(boss, k, unit).value(), k + " in one branch, " + when);
        }
    }

    private String live(String key) { return figureOf(catalogue.known(key), everything(boss, key, month, null), month); }

    private String value(String key) { return desk.figure(boss, key, month).value(); }

    private Set<String> ids(String key, Pick pick) { return new HashSet<>(everything(boss, key, pick, null).stream().map(Line::id).toList()); }

    private List<Line> everything(Viewer who, String key, Pick pick, String part) {
        List<Line> out = new ArrayList<>();
        String cursor = null;
        do {
            ListPage<Line> p = desk.records(who, key, pick, part, new ListRequest(null, null, out.size() > 50 ? 200 : 4, cursor, cursor == null));
            if (cursor == null && p.nextCursor() == null) assertEquals((long) p.items().size(), p.total());
            out.addAll(p.items());
            cursor = p.nextCursor();
        } while (cursor != null);
        assertEquals(out.size(), new HashSet<>(out.stream().map(Line::id).toList()).size(), key + ": a record is listed twice");
        return out;
    }

    /** The figure as somebody with a calculator gets it from the list on the screen. */
    private String figureOf(Measure m, List<Line> list, Pick pick) {
        if (SMALLEST.containsKey(m.key)) return Figures.say(m.unit(), list.stream().map(l -> new BigDecimal(l.values().get(SMALLEST.get(m.key)))).min(BigDecimal::compareTo).orElseThrow());
        if (m.key.equals("hr.turnover")) return hr.workforce(w.id(), pick.from(), pick.to(), boss.held()).turnoverPercent().toPlainString();
        String[] adds = ADDS.get(m.key);
        if (adds == null) return String.valueOf(list.size());
        // The list shows cents; the figure is worked out from what the records hold. For the margin that is more than the list shows.
        BigDecimal a = add(list, adds[0]);
        if (m.key.equals("fuel.margin")) a = jdbcMargin(pick);
        if (adds.length == 1) return Figures.say(m.unit(), a);
        return Figures.say(m.unit(), a.divide(adds[1].isEmpty() ? BigDecimal.valueOf(list.size()) : add(list, adds[1]), 6, RoundingMode.HALF_UP));
    }

    private static BigDecimal add(List<Line> list, String column) { return list.stream().map(l -> new BigDecimal(l.values().get(column))).reduce(BigDecimal.ZERO, BigDecimal::add); }

    /** As FuelService.generateMarginReport adds it up. */
    private BigDecimal jdbcMargin(Pick p) {
        String where = p.unit() == null ? "" : " AND t.depot_id = '" + w.north + "'";
        BigDecimal a = jdbc.queryForObject("SELECT COALESCE(sum(d.total_amount - d.cost_per_litre_at_sale * d.litres_delivered), 0) FROM fuel_deliveries d JOIN fuel_tanks t ON t.id = d.tank_id WHERE d.tenant_id = ? AND d.status = 'DELIVERED' AND d.cost_per_litre_at_sale IS NOT NULL AND d.delivered_at::date BETWEEN ? AND ?" + where, BigDecimal.class, w.tenant, p.from(), p.to());
        return a.add(jdbc.queryForObject("SELECT COALESCE(sum((d.price_per_litre - d.cost_per_litre_at_sale) * d.litres_dispensed), 0) FROM fuel_dispatches d JOIN fuel_tanks t ON t.id = d.tank_id WHERE d.tenant_id = ? AND d.dispatched_at::date BETWEEN ? AND ?" + where, BigDecimal.class, w.tenant, p.from(), p.to()));
    }

    private static void assertRefused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }
}
