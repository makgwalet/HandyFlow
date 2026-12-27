package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.measures.application.MeasureSql.Ask;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Sum;
import za.co.handyflow.platform.shared.Measure.Unit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Works out one figure for one person: the sum over the records that {@link Measure#rows} gives for them, or over the kept daily sums plus the days that changed. */
@Slf4j
@Component
@RequiredArgsConstructor
public class Figures {

    /** VALUE: there is a figure, zero too. NO_DATA: nothing was recorded. NOT_FOR_BRANCH: it exists only for the whole company. TOO_SLOW: ask for a report. */
    public enum State { VALUE, NO_DATA, NOT_FOR_BRANCH, TOO_SLOW }

    public record Part(String name, String value, long records) {}

    /**
     * @param value    text with the decimals of the unit; null unless the state is VALUE
     * @param previous the same for the period before; null when there is none, or nothing was recorded then
     * @param target   what was planned, when there is a plan
     * @param note     why there is no value
     */
    public record Figure(String key, State state, String value, String previous, String target, long records, List<Part> parts, String note, LocalDate from, LocalDate to, String period, String comparison) {}

    /** At a request somebody waits; a report may take this long before it goes to the background. */
    static final Duration PATIENCE = Duration.ofSeconds(8);
    /** On a home page: six figures, and the slow one must not hold up the others for long. */
    static final Duration AT_HOME = Duration.ofSeconds(3);
    static final int MOST_PARTS = 50;

    private record Total(BigDecimal a, BigDecimal b, BigDecimal least, long n) {
        static final Total NONE = new Total(BigDecimal.ZERO, BigDecimal.ZERO, null, 0);
        Total plus(Total o) { return new Total(a.add(o.a), b.add(o.b), least == null ? o.least : o.least == null ? least : least.min(o.least), n + o.n); }
    }

    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactions;
    private final BusinessCalendar calendar;
    private final Clock clock;
    private final DailySums sums;

    LocalDate today(Viewer who) { return calendar.today(who.tenant()); }

    Ask ask(Viewer who, Measure m, LocalDate from, LocalDate to, Catalogue.Cover cover) {
        LocalDate today = today(who);
        boolean now = m.period() == Measure.Period.NOW;
        return new Ask(who.tenant(), now ? today : m.period() == Measure.Period.TO_DATE ? MeasureSql.BEGINNING : from, now ? today : to, today, clock.instant(), calendar.zone(who.tenant()), cover.places());
    }

    public Figure of(Viewer who, Measure m, Periods.Range range, Catalogue.Cover cover) { return of(who, m, range, cover, PATIENCE); }

    /** @param most how long one query may take */
    Figure of(Viewer who, Measure m, Periods.Range range, Catalogue.Cover cover, Duration most) {
        boolean now = m.period() == Measure.Period.NOW;
        LocalDate from = now || m.period() == Measure.Period.TO_DATE ? null : range.from(), to = now ? today(who) : range.to();
        String period = now ? "Now" : m.period() == Measure.Period.TO_DATE ? "Up to " + to : range.label(), against = m.period() == Measure.Period.RANGE ? range.comparison() : null;
        if (cover.none()) return new Figure(m.key, State.NOT_FOR_BRANCH, null, null, null, 0, List.of(), cover.why(), from, to, period, null);
        Ask ask = ask(who, m, range.from(), range.to(), cover);
        try {
            return within(most, () -> {
                Map<String, Total> parts = parts(m, ask);
                Total all = parts.values().stream().reduce(Total.NONE, Total::plus);
                BigDecimal value = value(m, all, ask);
                if (value == null || all.n() == 0 && !recorded(m, ask)) return new Figure(m.key, State.NO_DATA, null, null, null, 0, List.of(), m.noData(), from, to, period, null);
                String previous = m.period() == Measure.Period.RANGE ? previous(m, ask.days(range.previousFrom(), range.previousTo())) : null;
                BigDecimal target = m.target() == null || cover.places() != null ? null : one(MeasureSql.of(m.target(), ask));
                return new Figure(m.key, State.VALUE, say(m.unit(), value), previous, target == null ? null : say(m.unit(), target), all.n(), shown(m, parts, ask), null, from, to, period, previous == null ? null : against);
            });
        } catch (DataAccessException e) {
            if (!tooSlow(e)) throw e;
            log.warn("[Measures] {} took longer than {} for {}", m.key, most, who.tenant().getValue());
            return new Figure(m.key, State.TOO_SLOW, null, null, null, 0, List.of(), "This is a lot to add up. Ask for a report; it is made in the background", from, to, period, null);
        }
    }

    private String previous(Measure m, Ask before) {
        Total t = parts(m, before).values().stream().reduce(Total.NONE, Total::plus);
        BigDecimal v = value(m, t, before);
        return v == null || t.n() == 0 && !recorded(m, before) ? null : say(m.unit(), v);
    }

    /** null when there is nothing to divide by, or nothing to take the smallest of */
    private BigDecimal value(Measure m, Total t, Ask ask) {
        return switch (m.sum()) {
            case COUNT -> BigDecimal.valueOf(t.n());
            case A -> t.a();
            case A_PER_B -> t.b().signum() == 0 ? null : t.a().divide(t.b(), 6, RoundingMode.HALF_UP);
            case SMALLEST_A -> t.least();
            case PERCENT_OF_BASE -> { BigDecimal base = one(MeasureSql.of(m.base(), ask)); yield base == null || base.signum() <= 0 ? null : t.a().multiply(BigDecimal.valueOf(100)).divide(base, 6, RoundingMode.HALF_UP); }
        };
    }

    private Map<String, Total> parts(Measure m, Ask ask) {
        Map<String, Total> out = new LinkedHashMap<>();
        if (m.list() != null) {
            for (Map<String, Object> r : m.list().of(ask.tenant(), ask.today(), ask.places())) { BigDecimal a = (BigDecimal) r.get("a"); out.merge(text(r.get("part")), new Total(a == null ? BigDecimal.ZERO : a, BigDecimal.ZERO, a, 1), Total::plus); }
            return out;
        }
        MeasureSql q = m.isHeavy() ? sums.read(m, ask) : MeasureSql.records(m, ask).then("SELECT m.part, count(*) AS n, sum(m.a) AS a, sum(m.b) AS b, min(m.a) AS least FROM ", " GROUP BY m.part");
        jdbc.query(q.sql(), (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            BigDecimal a = rs.getBigDecimal("a"), b = rs.getBigDecimal("b");
            out.merge(text(rs.getString("part")), new Total(a == null ? BigDecimal.ZERO : a, b == null ? BigDecimal.ZERO : b, rs.getBigDecimal("least"), rs.getLong("n")), Total::plus);
        }, q.values());
        return out;
    }

    private static String text(Object part) { return part == null ? "" : part.toString(); }

    private List<Part> shown(Measure m, Map<String, Total> parts, Ask ask) {
        if (m.partName() == null) return List.of();
        List<Map.Entry<String, Total>> all = new ArrayList<>(parts.entrySet());
        if (!m.partOrder().isEmpty()) all.sort(Comparator.comparingInt(e -> { int i = m.partOrder().indexOf(e.getKey()); return i < 0 ? 99 : i; }));
        else all.sort(Comparator.comparing((Map.Entry<String, Total> e) -> m.sum() == Sum.COUNT ? BigDecimal.valueOf(e.getValue().n()) : e.getValue().a().abs()).reversed().thenComparing(Map.Entry::getKey));
        return all.stream().limit(MOST_PARTS).map(e -> {
            BigDecimal v = m.sum() == Sum.PERCENT_OF_BASE ? e.getValue().a() : value(m, e.getValue(), ask);
            return new Part(e.getKey(), v == null ? null : m.sum() == Sum.PERCENT_OF_BASE ? v.stripTrailingZeros().toPlainString() : say(m.unit(), v), e.getValue().n());
        }).toList();
    }

    /** Whether there was anything to count: the difference between "none" and "we do not know". */
    private boolean recorded(Measure m, Ask ask) {
        if (m.recorded() == null) return false;
        MeasureSql q = MeasureSql.of(m.recorded(), ask);
        return !jdbc.queryForList("SELECT 1 FROM (" + q.sql() + ") x LIMIT 1", Integer.class, q.values()).isEmpty();
    }

    private BigDecimal one(MeasureSql q) { List<BigDecimal> l = jdbc.queryForList(q.sql(), BigDecimal.class, q.values()); return l.isEmpty() ? null : l.get(0); }

    static String say(Unit u, BigDecimal v) {
        int places = switch (u) { case COUNT -> 0; case MONEY, RAND_A_LITRE -> 2; case PERCENT, DAYS, LITRES -> 1; };
        return v.setScale(places, RoundingMode.HALF_UP).toPlainString();
    }

    /** One moment for all queries of one figure, and never longer than somebody waits. */
    <T> T within(Duration most, Supplier<T> work) {
        TransactionTemplate t = new TransactionTemplate(transactions);
        t.setReadOnly(true);
        t.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return t.execute(s -> {
            jdbc.queryForObject("SELECT set_config('statement_timeout', ?, true)", String.class, String.valueOf(most.toMillis()));
            return work.get();
        });
    }

    static boolean tooSlow(Throwable e) {
        for (Throwable t = e; t != null && t != t.getCause(); t = t.getCause()) if (t instanceof SQLException s && "57014".equals(s.getSQLState())) return true;
        return false;
    }

    Instant now() { return clock.instant(); }
}
