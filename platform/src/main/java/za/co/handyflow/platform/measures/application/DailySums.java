package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.measures.application.MeasureSql.Ask;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Daily sums for the measures that count too many records to add them up each time (V1538). A day in which something changed is marked by the database in the same
 * transaction as the change, and such a day, and today, are read from the records. So the figure is always that of the list, also right after a change; the job only makes
 * reading quicker. A company with few records needs no sums and gets none.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailySums {

    /** From so many records on, sums are kept. */
    static final int WORTH_IT = 5_000;
    private static final int MOST_PIECES = 20;

    record Days(LocalDate from, LocalDate to) {}

    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactions;
    private final BusinessCalendar calendar;
    private final Clock clock;
    private final List<MeasureSource> sources;

    @Autowired(required = false)
    private SchedulerLease lease;

    // ── Reading ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The totals by part, in one query. Call it inside one repeatable read, so that the marks and the sums are of the same moment. */
    MeasureSql read(Measure m, Ask ask) {
        List<Days> live = live(m.key, ask);
        List<Object> args = new ArrayList<>();
        List<String> pieces = new ArrayList<>();
        for (Days d : live) {
            MeasureSql r = MeasureSql.records(m, ask.days(d.from(), d.to()));
            pieces.add("SELECT m.part, count(*) AS n, sum(m.a) AS a, sum(m.b) AS b FROM " + r.sql() + " GROUP BY m.part");
            args.addAll(r.args());
        }
        for (Days d : without(ask, live)) {
            pieces.add("SELECT s.part, sum(s.row_count) AS n, sum(s.a) AS a, sum(s.b) AS b FROM measure_daily s WHERE s.tenant_id = CAST(? AS uuid) AND s.measure_key = ? AND s.day BETWEEN CAST(? AS date) AND CAST(? AS date)" + (ask.places() == null ? "" : " AND s.place = ANY(CAST(? AS uuid[]))") + " GROUP BY s.part");
            args.addAll(List.of(ask.tenant().getValue().toString(), m.key, d.from().toString(), d.to().toString()));
            if (ask.places() != null) args.add(MeasureSql.array(ask.places()));
        }
        return new MeasureSql("SELECT part, sum(n) AS n, sum(a) AS a, sum(b) AS b, NULL::numeric AS least FROM (" + String.join(" UNION ALL ", pieces) + ") x GROUP BY part", args);
    }

    /** The days that have to be read from the records. */
    private List<Days> live(String key, Ask ask) {
        UUID t = ask.tenant().getValue();
        List<Days> kept = jdbc.query("SELECT from_day, to_day FROM measure_ranges WHERE tenant_id = ? AND measure_key = ?", (rs, i) -> new Days(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class)), t, key);
        Days all = new Days(ask.from(), ask.to());
        if (kept.isEmpty() || kept.get(0).from().isAfter(ask.to()) || kept.get(0).to().isBefore(ask.from())) return List.of(all);
        List<LocalDate> marked = jdbc.query("SELECT DISTINCT day FROM measure_touched WHERE tenant_id = ? AND measure_key = ? AND (day IS NULL OR day BETWEEN ? AND ?) ORDER BY day NULLS FIRST", (rs, i) -> rs.getObject(1, LocalDate.class), t, key, ask.from(), ask.to());
        if (!marked.isEmpty() && marked.get(0) == null) return List.of(all);
        List<Days> out = new ArrayList<>();
        if (ask.from().isBefore(kept.get(0).from())) out.add(new Days(ask.from(), kept.get(0).from().minusDays(1)));
        for (LocalDate d : marked) if (!d.isBefore(kept.get(0).from()) && !d.isAfter(kept.get(0).to())) out.add(new Days(d, d));
        if (ask.to().isAfter(kept.get(0).to())) out.add(new Days(kept.get(0).to().plusDays(1), ask.to()));
        return pieces(out);
    }

    /** Neighbours become one piece; and when there are still too many, those that lie closest together do too. */
    static List<Days> pieces(List<Days> sorted) {
        List<Days> out = new ArrayList<>(sorted);
        for (long gap = 1; ; gap *= 2) {
            for (int i = out.size() - 1; i > 0; i--) if (java.time.temporal.ChronoUnit.DAYS.between(out.get(i - 1).to(), out.get(i).from()) <= gap) { out.set(i - 1, new Days(out.get(i - 1).from(), out.get(i).to())); out.remove(i); }
            if (out.size() <= MOST_PIECES) return out;
        }
    }

    private static List<Days> without(Ask ask, List<Days> live) {
        List<Days> out = new ArrayList<>();
        LocalDate at = ask.from();
        for (Days d : live) { if (d.from().isAfter(at)) out.add(new Days(at, d.from().minusDays(1))); at = d.to().plusDays(1); }
        if (!at.isAfter(ask.to())) out.add(new Days(at, ask.to()));
        return out;
    }

    // ── Keeping them ────────────────────────────────────────────────────────────────────────────────────────────────

    /** The companies in which something changed. */
    @Scheduled(fixedDelay = 600_000, initialDelay = 180_000)
    public void addUp() { SchedulerLease.run(lease, "measures.DailySums.addUp", Duration.ofHours(2), () -> all("SELECT DISTINCT tenant_id FROM measure_touched", false)); }

    /** Every company, so that yesterday is added and a company that has grown gets its sums. */
    @Scheduled(cron = "0 20 1 * * *", zone = "Africa/Johannesburg")
    public void addYesterday() { SchedulerLease.run(lease, "measures.DailySums.addYesterday", Duration.ofHours(4), () -> all("SELECT id FROM tenants", true)); }

    void all(String companies, boolean night) {
        for (UUID t : jdbc.queryForList(companies, UUID.class))
            for (MeasureSource s : sources) for (Measure m : s.measures()) if (m.isHeavy())
                try { TenantSession.company(t, () -> keep(TenantId.of(t), m, night)); }
                catch (RuntimeException e) { log.error("[Measures] the sums of {} for {} are not up to date: {}", m.key, t, e.toString()); }
    }

    /** Safe to repeat. What is saved while it runs keeps its mark, because this only removes the marks that it saw. */
    void keep(TenantId tenant, Measure m, boolean night) {
        UUID t = tenant.getValue();
        LocalDate today = calendar.today(tenant), yesterday = today.minusDays(1);
        LocalDate start = m.period() == Measure.Period.TO_DATE ? MeasureSql.BEGINNING : today.withDayOfMonth(1).minusMonths(25);
        TransactionTemplate one = new TransactionTemplate(transactions);
        one.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        one.executeWithoutResult(x -> {
            List<Days> kept = jdbc.query("SELECT from_day, to_day FROM measure_ranges WHERE tenant_id = ? AND measure_key = ?", (rs, i) -> new Days(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class)), t, m.key);
            List<LocalDate> marked = jdbc.query("SELECT DISTINCT day FROM measure_touched WHERE tenant_id = ? AND measure_key = ? ORDER BY day NULLS FIRST", (rs, i) -> rs.getObject(1, LocalDate.class), t, m.key);
            if (marked.isEmpty() && !night) return;
            boolean anew = kept.isEmpty() || !marked.isEmpty() && marked.get(0) == null;
            Days have = anew ? null : kept.get(0);
            List<Days> todo = new ArrayList<>();
            if (anew) todo.add(new Days(start, yesterday));
            else {
                for (LocalDate d : marked) if (!d.isBefore(have.from()) && !d.isAfter(have.to())) todo.add(new Days(d, d));
                if (have.to().isBefore(yesterday)) todo.add(new Days(have.to().plusDays(1), yesterday));
                todo = pieces(todo);
            }
            if (kept.isEmpty() && !worthIt(m, ask(tenant, start, yesterday, today))) todo = List.of();
            else if (!todo.isEmpty()) {
                if (anew) jdbc.update("DELETE FROM measure_daily WHERE tenant_id = ? AND measure_key = ?", t, m.key);
                for (Days d : todo) {
                    jdbc.update("DELETE FROM measure_daily WHERE tenant_id = ? AND measure_key = ? AND day BETWEEN ? AND ?", t, m.key, d.from(), d.to());
                    MeasureSql r = MeasureSql.records(m, ask(tenant, d.from(), d.to(), today));
                    List<Object> args = new ArrayList<>(List.of(t, m.key));
                    args.addAll(r.args());
                    jdbc.update("INSERT INTO measure_daily (tenant_id, measure_key, day, place, part, row_count, a, b) SELECT ?, ?, m.day, m.place, m.part, count(*), sum(m.a), sum(m.b) FROM " + r.sql() + " GROUP BY m.day, m.place, m.part", args.toArray());
                }
                jdbc.update("INSERT INTO measure_ranges (tenant_id, measure_key, from_day, to_day) VALUES (?, ?, ?, ?) ON CONFLICT (tenant_id, measure_key) DO UPDATE SET from_day = EXCLUDED.from_day, to_day = EXCLUDED.to_day, built_at = now()",
                        t, m.key, anew ? start : have.from(), yesterday);
            }
            jdbc.update("DELETE FROM measure_touched WHERE tenant_id = ? AND measure_key = ?", t, m.key);
        });
    }

    private Ask ask(TenantId tenant, LocalDate from, LocalDate to, LocalDate today) { return new Ask(tenant, from, to, today, clock.instant(), calendar.zone(tenant), null); }

    private boolean worthIt(Measure m, Ask ask) {
        MeasureSql r = MeasureSql.records(m, ask).then("SELECT count(*) FROM (SELECT 1 FROM ", " LIMIT " + WORTH_IT + ") x");
        Integer n = jdbc.queryForObject(r.sql(), Integer.class, r.values());
        return n != null && n >= WORTH_IT;
    }
}
