package za.co.handyflow.platform.shared;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link UsageMeter} with one query that gives a row for each unit: its ID, or NULL for a person who has no user. In the query {@code :tenant} stands for the company and
 * {@code :from} and {@code :to} for the first moment of the month and of the next one, South African time.
 */
public abstract class SqlUsageMeter implements UsageMeter {

    private static final Pattern NAME = Pattern.compile(":(tenant|from|to)\\b");

    private final JdbcTemplate jdbc;
    private final String moduleKey, unit, units, sql;
    private final boolean seats;
    private final List<String> names = new ArrayList<>();

    protected SqlUsageMeter(JdbcTemplate jdbc, String moduleKey, String unit, String units, boolean seats, String sql) {
        this.jdbc = jdbc; this.moduleKey = moduleKey; this.unit = unit; this.units = units; this.seats = seats;
        Matcher m = NAME.matcher(sql);
        while (m.find()) names.add(m.group(1));
        if (!names.contains("tenant")) throw new IllegalArgumentException("The query does not name the company");
        this.sql = NAME.matcher(sql).replaceAll("?");
    }

    @Override public String moduleKey() { return moduleKey; }
    @Override public String unit() { return unit; }
    @Override public String units() { return units; }
    @Override public boolean seats() { return seats; }

    @Override
    public Count count(UUID tenantId, YearMonth month) {
        Timestamp from = start(month), to = start(month.plusMonths(1));
        Object[] args = names.stream().map(n -> switch (n) { case "tenant" -> tenantId; case "from" -> from; default -> to; }).toArray();
        List<UUID> found = jdbc.query(sql, (rs, i) -> rs.getObject(1, UUID.class), args);
        return new Count(found.size(), new HashSet<>(found.stream().filter(Objects::nonNull).toList()));
    }

    private static Timestamp start(YearMonth m) { return Timestamp.from(m.atDay(1).atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant()); }
}
