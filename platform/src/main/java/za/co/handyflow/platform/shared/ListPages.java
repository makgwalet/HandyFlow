package za.co.handyflow.platform.shared;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Reads one page of a {@link ListQuery}. The next page begins after the last row that was shown, not at a row number, so it costs the same however far one goes,
 * and rows that are added meanwhile are neither shown twice nor skipped.
 */
@Component
@RequiredArgsConstructor
public class ListPages {

    /** Where a page ended. The parts are kept apart by a zero character, which a text in PostgreSQL cannot hold. */
    private record Place(String sort, UUID id, List<String> values) {
        String text() { return Base64.getUrlEncoder().withoutPadding().encodeToString((sort + "\0" + id + "\0" + String.join("\0", values)).getBytes(StandardCharsets.UTF_8)); }

        static HandyFlowException lost() { return wrong("This page cannot be found. Start again at the first page."); }

        static Place of(String cursor) {
            try {
                String[] p = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\0", -1);
                return new Place(p[0], UUID.fromString(p[1]), List.of(p).subList(2, p.length));
            } catch (RuntimeException e) {
                throw Place.lost();
            }
        }
    }

    private record Row<T>(T item, List<String> values, UUID id) {}

    private final JdbcTemplate jdbc;

    /** Not in the constructor, so that a test without Hibernate can still page a list that is read with SQL. */
    @PersistenceContext
    private EntityManager em;

    /**
     * For a list whose rows are entities: the page's ids first, then those entities together, in the same order.
     *
     * @param type an entity with an id and a tenantId; it is read for this company only, like the ids
     * @param view how the list shows them, all at once so that it can fetch names together
     */
    public <E, T> ListPage<T> page(ListQuery query, ListRequest ask, Class<E> type, Function<E, UUID> id, Function<List<E>, List<T>> view) {
        return page(query, ask, ids -> read(type, query.tenant, ids), id, view);
    }

    /** The same, for a list that already has its own way to read rows: {@code load} gets the ids of the page and must itself keep to the company. */
    public <E, T> ListPage<T> page(ListQuery query, ListRequest ask, Function<List<UUID>, ? extends Collection<E>> load, Function<E, UUID> id, Function<List<E>, List<T>> view) {
        ListPage<UUID> ids = rows(query, ask, query.id, (rs, i) -> rs.getObject(1, UUID.class));
        if (ids.items().isEmpty()) return new ListPage<>(List.of(), null, ids.total());
        Map<UUID, E> found = new HashMap<>();
        for (E e : load.apply(ids.items())) found.put(id.apply(e), e);
        return new ListPage<>(view.apply(ids.items().stream().map(found::get).filter(java.util.Objects::nonNull).toList()), ids.nextCursor(), ids.total());
    }

    private <E> List<E> read(Class<E> type, TenantId tenant, List<UUID> ids) {
        boolean whole = em.getMetamodel().entity(type).getAttribute("tenantId").getJavaType() == TenantId.class;   // others keep the bare UUID
        return em.createQuery("SELECT e FROM " + type.getSimpleName() + " e WHERE e.tenantId = :tenant AND e.id IN :ids", type)
                .setParameter("tenant", whole ? tenant : tenant.getValue()).setParameter("ids", ids).getResultList();
    }

    /** For a list whose rows are read with SQL. {@code columns} comes first in the select list, so the mapper counts from 1. */
    public <T> ListPage<T> rows(ListQuery query, ListRequest asked, String columns, RowMapper<T> mapper, Object... columnArgs) {
        ListRequest ask = asked == null ? ListRequest.FIRST : asked;
        query.words(ask.q());
        String name = ask.sort() == null || ask.sort().isBlank() ? query.sorts.keySet().iterator().next() : ask.sort().trim();
        boolean other = name.startsWith("-");
        ListQuery.Sort sort = query.sorts.get(other ? name.substring(1) : name);
        if (sort == null) throw wrong("This list can be sorted by " + String.join(", ", query.sorts.keySet()));
        // "-createdAt" is newest first, also for a list that is newest first by itself.
        boolean asksDown = ask.sort() != null && !ask.sort().isBlank() ? other : sort.descending();

        String way = (asksDown ? "-" : "") + (other ? name.substring(1) : name);

        String from = " FROM " + query.table + " r" + query.joins + " WHERE " + query.where;
        List<Object> base = new ArrayList<>(query.joinArgs);
        base.addAll(query.args);
        Long total = ask.counts() ? jdbc.queryForObject("SELECT count(*)" + from, Long.class, base.toArray()) : null;

        List<Object> args = new ArrayList<>(List.of(columnArgs));
        args.addAll(base);
        String after = "";
        if (ask.cursor() != null && !ask.cursor().isBlank()) {
            Place p = Place.of(ask.cursor().trim());
            if (!p.sort().equals(way)) throw wrong("The order was changed. Start again at the first page.");
            if (p.values().size() != sort.keys().size()) throw Place.lost();
            StringBuilder names = new StringBuilder(), marks = new StringBuilder();
            for (ListQuery.Key k : sort.keys()) { names.append(k.expression()).append(", "); marks.append("?::").append(k.type()).append(", "); }
            after = " AND (" + names + query.id + ") " + (asksDown ? "<" : ">") + " (" + marks + "?::uuid)";
            args.addAll(p.values());
            args.add(p.id().toString());
        }
        String down = asksDown ? " DESC" : "";
        int size = ask.rows(), keys = sort.keys().size();
        StringBuilder values = new StringBuilder(), order = new StringBuilder();
        for (int k = 0; k < keys; k++) {
            values.append(", (").append(sort.keys().get(k).expression()).append(")::text AS list_sort_").append(k);
            order.append(sort.keys().get(k).expression()).append(down).append(", ");
        }
        List<Row<T>> rows;
        try {
            rows = jdbc.query("SELECT " + columns + values + ", " + query.id + " AS list_row_id" + from + after + " ORDER BY " + order + query.id + down + " LIMIT " + (size + 1),
                    (rs, i) -> {
                        List<String> at = new ArrayList<>(keys);
                        for (int k = 0; k < keys; k++) at.add(rs.getString("list_sort_" + k));
                        return new Row<>(mapper.mapRow(rs, i), at, rs.getObject("list_row_id", UUID.class));
                    }, args.toArray());
        } catch (DataAccessException e) {
            // Somebody changed the text of the cursor, so that it no longer holds a date or a number.
            if (!after.isEmpty() && e.getMostSpecificCause() instanceof SQLException x && x.getSQLState() != null && x.getSQLState().startsWith("22")) throw Place.lost();
            throw e;
        }
        boolean more = rows.size() > size;
        List<Row<T>> shown = more ? rows.subList(0, size) : rows;
        String next = more ? new Place(way, shown.get(size - 1).id(), shown.get(size - 1).values()).text() : null;
        return new ListPage<>(shown.stream().map(Row::item).toList(), next, total);
    }

    private static HandyFlowException wrong(String message) { return new HandyFlowException(message, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"); }
}
