package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What clients owe the practice, by how late it is. Only invoices that have gone out and have a balance count. */
@Service
@RequiredArgsConstructor
public class BkDebtorsService {

    private final JdbcTemplate jdbc;
    private final BkClientAccessService access;

    public record Row(UUID clientId, String clientName, BigDecimal current, BigDecimal d1to30, BigDecimal d31to60, BigDecimal d61to90, BigDecimal d90plus,
                      BigDecimal total, long oldestDaysLate, int invoices) {}
    public record Report(LocalDate asAt, List<Row> rows, Row totals) {}

    private record Inv(UUID clientId, String clientName, LocalDate due, BigDecimal balance, String bucket) {}

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, LocalDate today) {
        List<Inv> all = jdbc.query("""
                SELECT i.client_id, c.trading_name, i.due_date, i.total, i.amount_paid, i.status
                  FROM bk_invoices i JOIN bk_clients c ON c.id = i.client_id WHERE i.tenant_id = ?""",
                (rs, n) -> {
                    BigDecimal total = rs.getBigDecimal(4), paid = rs.getBigDecimal(5);
                    if (!BkAgingRules.isOwed(rs.getString(6), total, paid)) return null;
                    LocalDate due = rs.getDate(3).toLocalDate();
                    return new Inv(rs.getObject(1, UUID.class), rs.getString(2), due, total.subtract(paid), BkAgingRules.bucket(due, today));
                }, tenantId.getValue()).stream().filter(java.util.Objects::nonNull).toList();
        all = access.visible(tenantId, all, Inv::clientId);

        Map<UUID, List<Inv>> byClient = new LinkedHashMap<>();
        for (Inv i : all) byClient.computeIfAbsent(i.clientId(), k -> new java.util.ArrayList<>()).add(i);
        List<Row> rows = byClient.values().stream().map(l -> row(l.get(0).clientId(), l.get(0).clientName(), l, today))
                .sorted(Comparator.comparing(Row::total).reversed().thenComparing(Row::clientName)).toList();
        return new Report(today, rows, row(null, "Total", all, today));
    }

    private static Row row(UUID clientId, String name, List<Inv> l, LocalDate today) {
        BigDecimal cur = sum(l, BkAgingRules.CURRENT), a = sum(l, BkAgingRules.D1_30), b = sum(l, BkAgingRules.D31_60),
                c = sum(l, BkAgingRules.D61_90), d = sum(l, BkAgingRules.D90_PLUS);
        long oldest = l.stream().mapToLong(i -> Math.max(BkAgingRules.daysLate(i.due(), today), 0)).max().orElse(0);
        return new Row(clientId, name, cur, a, b, c, d, cur.add(a).add(b).add(c).add(d), oldest, l.size());
    }

    private static BigDecimal sum(List<Inv> l, String bucket) {
        return l.stream().filter(i -> i.bucket().equals(bucket)).map(Inv::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
