package za.co.handyflow.platform.measures.application;

import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Puts the values into the queries of {@link Measure}: always as parameters, never as text. */
record MeasureSql(String sql, List<Object> args) {

    /** The beginning, for what builds up over the years. */
    static final LocalDate BEGINNING = LocalDate.of(1900, 1, 1);

    /** What a query is asked for. @param places null: no limit */
    record Ask(TenantId tenant, LocalDate from, LocalDate to, LocalDate today, Instant now, ZoneId zone, Set<UUID> places) {
        Ask days(LocalDate f, LocalDate t) { return new Ask(tenant, f, t, today, now, zone, places); }
    }

    private static final Pattern WORD = Pattern.compile("(?<!:):([a-z]+)|\\{in:");

    static MeasureSql of(String text, Ask a) {
        List<Object> args = new ArrayList<>();
        StringBuilder out = new StringBuilder();
        Matcher m = WORD.matcher(text);
        int at = 0;
        while (m.find(at)) {
            out.append(text, at, m.start());
            if (m.group(1) == null) {
                int end = closing(text, m.end());
                String column = text.substring(m.end(), end);
                if (a.places() == null) out.append("TRUE");
                else { out.append('(').append(column).append(") = ANY(CAST(? AS uuid[]))"); args.add(array(a.places())); }
                at = end + 1;
                continue;
            }
            switch (m.group(1)) {
                case "tenant" -> put(out, args, "uuid", a.tenant().getValue().toString());
                case "from" -> put(out, args, "date", a.from().toString());
                case "to" -> put(out, args, "date", a.to().toString());
                case "today" -> put(out, args, "date", a.today().toString());
                case "start" -> put(out, args, "timestamptz", a.from().atStartOfDay(a.zone()).toInstant().toString());
                case "end" -> put(out, args, "timestamptz", a.to().plusDays(1).atStartOfDay(a.zone()).toInstant().toString());
                case "now" -> put(out, args, "timestamptz", a.now().toString());
                case "zone" -> put(out, args, "text", a.zone().getId());
                default -> throw new IllegalStateException("Unknown word :" + m.group(1));
            }
            at = m.end();
        }
        return new MeasureSql(out.append(text.substring(at)).toString(), args);
    }

    private static void put(StringBuilder out, List<Object> args, String type, String value) { out.append("CAST(? AS ").append(type).append(')'); args.add(value); }

    private static int closing(String text, int from) {
        int end = text.indexOf('}', from);
        if (end < 0) throw new IllegalStateException("{in: without }");
        return end;
    }

    static String array(Set<UUID> ids) { return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")); }

    /** The records themselves, as a table called m. The places are asked for here too, so a measure cannot forget them. */
    static MeasureSql records(Measure m, Ask a) {
        MeasureSql r = of(m.rows(), a);
        if (a.places() == null) return new MeasureSql("(" + r.sql() + ") m WHERE TRUE", r.args());
        List<Object> args = new ArrayList<>(r.args());
        args.add(array(a.places()));
        return new MeasureSql("(" + r.sql() + ") m WHERE m.place = ANY(CAST(? AS uuid[]))", args);
    }

    MeasureSql then(String before, String after, Object... more) {
        List<Object> all = new ArrayList<>(args);
        all.addAll(List.of(more));
        return new MeasureSql(before + sql + after, all);
    }

    Object[] values() { return args.toArray(); }
}
