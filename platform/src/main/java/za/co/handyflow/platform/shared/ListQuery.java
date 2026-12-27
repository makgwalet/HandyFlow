package za.co.handyflow.platform.shared;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which rows a list holds, in SQL. The company is always the first condition. The table is called {@code r}.
 * <pre>
 * ListQuery.of("clinic_claims", tenantId).and("r.status = ?", status).newest("createdAt", Key.time("r.created_at"))
 * </pre>
 * Table, column and sort texts are written in the code, never taken from a request. Values go in as parameters.
 */
public final class ListQuery {

    /** One part of an order. {@code expression} must never be null, because a row with an empty sort value has no place in the order. */
    public record Key(String expression, String type) {
        public static Key text(String e) { return new Key(e, "text"); }
        public static Key number(String e) { return new Key(e, "numeric"); }
        public static Key day(String e) { return new Key(e, "date"); }
        /** A column without time zone. */
        public static Key time(String e) { return new Key(e, "timestamp"); }
        /** A column with time zone. */
        public static Key instant(String e) { return new Key(e, "timestamptz"); }
        /** The newest first inside an order that begins with the lowest. */
        public static Key newestFirst(String time) { return number("-extract(epoch FROM " + time + ")"); }
    }

    record Sort(List<Key> keys, boolean descending) {}

    final String table;
    final TenantId tenant;
    final StringBuilder joins = new StringBuilder(), where = new StringBuilder("r.tenant_id = ?");
    final List<Object> joinArgs = new ArrayList<>(), args = new ArrayList<>();
    final Map<String, Sort> sorts = new LinkedHashMap<>();
    String id = "r.id";
    private List<String> searched = List.of();

    private ListQuery(String table, TenantId tenant) {
        this.table = table;
        this.tenant = tenant;
        args.add(tenant.getValue());
    }

    public static ListQuery of(String table, TenantId tenant) { return new ListQuery(table, tenant); }

    /** For a table whose key is not called id. */
    public ListQuery id(String expression) { id = expression; return this; }

    public ListQuery join(String sql, Object... values) {
        joins.append(' ').append(sql);
        joinArgs.addAll(List.of(values));
        return this;
    }

    /** One more condition. When its values are null or blank the condition is left out: that filter was not used. */
    public ListQuery and(String condition, Object... values) {
        if (values == null) return this;
        if (values.length > 0 && java.util.Arrays.stream(values).allMatch(v -> v == null || v instanceof String t && t.isBlank())) return this;
        where.append(" AND (").append(condition).append(')');
        for (Object v : values) args.add(v instanceof java.time.Instant t ? java.sql.Timestamp.from(t) : v);
        return this;
    }

    /** Only these. Null: no limit. Empty: nothing at all. */
    public ListQuery in(String column, Collection<UUID> only) {
        if (only == null) return this;
        where.append(" AND ").append(column).append(" = ANY(string_to_array(?, ',')::uuid[])");
        args.add(joined(only));
        return this;
    }

    /** All but these. */
    public ListQuery notIn(String column, Collection<UUID> without) {
        if (without == null || without.isEmpty()) return this;
        where.append(" AND NOT ").append(column).append(" = ANY(string_to_array(?, ',')::uuid[])");
        args.add(joined(without));
        return this;
    }

    public ListQuery search(String... columns) { searched = List.of(columns); return this; }

    /** A sort name that begins with the lowest. The first one declared is the usual order of the list. Rows that are equal come in the order of their id. */
    public ListQuery by(String name, Key... keys) { sorts.put(name, new Sort(List.of(keys), false)); return this; }

    /** A sort name that begins with the highest or newest. */
    public ListQuery newest(String name, Key... keys) { sorts.put(name, new Sort(List.of(keys), true)); return this; }

    void words(String q) {
        if (q == null || q.isBlank() || searched.isEmpty()) return;
        String like = "%" + q.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        where.append(" AND (").append(String.join(" OR ", searched.stream().map(c -> "lower(" + c + ") LIKE ?").toList())).append(')');
        searched.forEach(c -> args.add(like));
    }

    /** For {@code = ANY(string_to_array(?, ',')::uuid[])}. */
    public static String joined(Collection<UUID> ids) { return String.join(",", ids.stream().map(UUID::toString).toList()); }
}
