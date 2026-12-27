package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.measures.application.MeasureSql.Ask;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Column;
import za.co.handyflow.platform.shared.Measure.Shown;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The records behind a figure, a page at a time: the same query as the figure, so what is counted is what is listed. */
@Component
@RequiredArgsConstructor
public class Records {

    /** @param values one per column, as text: money with two decimals, a day as 2026-12-27, a moment with its offset; null when empty */
    public record Line(String id, LocalDate day, String part, Map<String, String> values, String link) {}

    private final JdbcTemplate jdbc;
    private final Figures figures;

    /** The columns that this person may see. */
    static List<Column> columns(Measure m, Viewer who) { return m.columns().stream().filter(c -> c.needs().isEmpty() || c.needs().stream().anyMatch(who::has)).toList(); }

    /** @param part only this group, or null */
    public ListPage<Line> page(Viewer who, Measure m, LocalDate from, LocalDate to, Catalogue.Cover cover, String part, ListRequest asked) {
        if (cover.none()) return new ListPage<>(List.of(), null, 0L);
        int size = asked.size() == null ? ListRequest.USUAL : Math.max(1, Math.min(asked.size(), ListRequest.MOST));
        Ask ask = figures.ask(who, m, from, to, cover);
        List<Column> columns = columns(m, who);
        String[] after = asked.cursor() == null || asked.cursor().isBlank() ? null : cursor(asked.cursor());
        try {
            return figures.within(Figures.PATIENCE, () -> {
                List<Line> rows = m.list() != null ? listed(m, ask, columns, part, after, size + 1) : read(m, ask, columns, part, after, size + 1);
                Long total = Boolean.TRUE.equals(asked.total()) ? total(m, ask, part) : null;
                boolean more = rows.size() > size;
                List<Line> shown = more ? List.copyOf(rows.subList(0, size)) : rows;
                return new ListPage<>(shown, more ? cursor(shown.get(size - 1)) : null, total);
            });
        } catch (DataAccessException e) {
            if (!Figures.tooSlow(e)) throw e;
            throw new HandyFlowException("This list is too long to show here. Ask for a report; it is made in the background.", HttpStatus.UNPROCESSABLE_ENTITY, "TOO_SLOW");
        }
    }

    private List<Line> read(Measure m, Ask ask, List<Column> columns, String part, String[] after, int rows) {
        // A long period with many records: the first page is nearly always in the last days, and those are quick to read.
        LocalDate end = after == null || m.isOldestFirst() ? ask.to() : LocalDate.parse(after[0]);
        if (m.isHeavy() && !m.isOldestFirst() && end.minusDays(7).isAfter(ask.from())) {
            List<Line> found = query(m, ask.days(end.minusDays(7), end), columns, part, after, rows);
            if (found.size() == rows) return found;
        }
        return query(m, ask, columns, part, after, rows);
    }

    private List<Line> query(Measure m, Ask ask, List<Column> columns, String part, String[] after, int rows) {
        MeasureSql q = select(m, ask, part);
        List<Object> args = new ArrayList<>(q.args());
        String sql = q.sql();
        if (after != null) { sql += " AND (m.day, m.row_id) " + (m.isOldestFirst() ? ">" : "<") + " (CAST(? AS date), ?)"; args.add(after[0]); args.add(after[1]); }
        args.add(rows);
        return jdbc.query(sql + order(m) + " LIMIT ?", (rs, i) -> line(rs, columns), args.toArray());
    }

    static String order(Measure m) { return m.isOldestFirst() ? " ORDER BY m.day, m.row_id" : " ORDER BY m.day DESC, m.row_id DESC"; }

    static MeasureSql select(Measure m, Ask ask, String part) {
        MeasureSql r = MeasureSql.records(m, ask);
        return part == null ? r.then("SELECT * FROM ", "") : r.then("SELECT * FROM ", " AND m.part = ?", part);
    }

    private long total(Measure m, Ask ask, String part) {
        if (m.list() != null) return m.list().of(ask.tenant(), ask.today(), ask.places()).stream().filter(r -> part == null || part.equals(r.get("part"))).count();
        MeasureSql r = MeasureSql.records(m, ask);
        MeasureSql q = part == null ? r.then("SELECT count(*) FROM ", "") : r.then("SELECT count(*) FROM ", " AND m.part = ?", part);
        Long n = jdbc.queryForObject(q.sql(), Long.class, q.values());
        return n == null ? 0 : n;
    }

    static Line line(ResultSet rs, List<Column> columns) throws SQLException {
        Map<String, String> v = new LinkedHashMap<>();
        for (Column c : columns) v.put(c.name(), say(c.shown(), rs.getObject(c.name())));
        return new Line(rs.getString("row_id"), rs.getObject("day", LocalDate.class), rs.getString("part"), v, rs.getString("link"));
    }

    /** For a measure that a module works out in Java. It is short, so it is sorted here. */
    List<Line> listed(Measure m, Ask ask, List<Column> columns, String part, String[] after, int rows) {
        Comparator<Line> order = Comparator.comparing(Line::day).thenComparing(Line::id);
        Comparator<Line> way = m.isOldestFirst() ? order : order.reversed();
        Line last = after == null ? null : new Line(after[1], LocalDate.parse(after[0]), null, null, null);
        return m.list().of(ask.tenant(), ask.today(), ask.places()).stream().filter(r -> part == null || part.equals(r.get("part"))).map(r -> {
            Map<String, String> v = new LinkedHashMap<>();
            for (Column c : columns) v.put(c.name(), say(c.shown(), r.get(c.name())));
            return new Line((String) r.get("row_id"), (LocalDate) r.get("day"), (String) r.get("part"), v, (String) r.get("link"));
        }).sorted(way).filter(l -> last == null || way.compare(l, last) > 0).limit(rows).toList();
    }

    static String say(Shown how, Object v) {
        if (v == null) return null;
        return switch (how) {
            case MONEY -> new BigDecimal(v.toString()).setScale(2, RoundingMode.HALF_UP).toPlainString();
            case NUMBER, PERCENT -> { BigDecimal n = new BigDecimal(v.toString()).stripTrailingZeros(); yield (n.scale() < 0 ? n.setScale(0) : n.scale() > 3 ? n.setScale(3, RoundingMode.HALF_UP) : n).toPlainString(); }
            case MOMENT -> v instanceof Timestamp t ? t.toInstant().toString() : v.toString();
            case DAY, TEXT -> v.toString();
        };
    }

    private static String cursor(Line l) { return Base64.getUrlEncoder().withoutPadding().encodeToString((l.day() + "|" + l.id()).getBytes(StandardCharsets.UTF_8)); }

    private static String[] cursor(String s) {
        try {
            String[] p = new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8).split("\\|", 2);
            LocalDate.parse(p[0]);
            if (p.length == 2) return p;
        } catch (RuntimeException e) { /* not one of ours */ }
        throw Periods.refuse("This page of the list does not exist. Start again from the first page.");
    }
}
