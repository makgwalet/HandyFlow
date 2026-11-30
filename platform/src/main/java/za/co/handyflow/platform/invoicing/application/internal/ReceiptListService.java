package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptListRules.Filter;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptListRules.Row;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptListRules.Summary;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Every receipt of the company, narrowed by kind, customer, dates or text, with totals over all that match. Read-only. */
@Service
@RequiredArgsConstructor
public class ReceiptListService {

    private static final int MAX_PAGE = 200;

    private final JdbcTemplate jdbc;

    public record Page(List<Row> rows, long total, Summary summary) {}

    @Transactional(readOnly = true)
    public Page list(TenantId tenantId, Filter filter, int page, int size, String sort, boolean ascending) {
        var where = ReceiptListRules.where(tenantId.getValue(), filter);
        int limit = Math.max(1, Math.min(size, MAX_PAGE));
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM customer_receipts WHERE " + where.sql(), Long.class, where.params().toArray());
        Summary summary = jdbc.queryForObject("SELECT COUNT(*), COALESCE(SUM(amount),0), COALESCE(SUM(allocated),0) FROM customer_receipts WHERE " + where.sql(),
                (rs, i) -> new Summary(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(2).subtract(rs.getBigDecimal(3))), where.params().toArray());
        List<Object> params = new ArrayList<>(where.params());
        params.add(limit);
        params.add(Math.max(0, page) * (long) limit);
        List<Row> rows = jdbc.query("SELECT id, receipt_number, customer_id, kind, amount, allocated, received_on, method, reference FROM customer_receipts WHERE "
                        + where.sql() + ReceiptListRules.orderBy(sort, ascending) + " LIMIT ? OFFSET ?",
                (rs, i) -> {
                    BigDecimal amount = rs.getBigDecimal("amount"), allocated = rs.getBigDecimal("allocated");
                    return new Row(rs.getObject("id", java.util.UUID.class), rs.getString("receipt_number"), rs.getObject("customer_id", java.util.UUID.class),
                            rs.getString("kind"), amount, allocated, amount.subtract(allocated), rs.getDate("received_on").toLocalDate(), rs.getString("method"), rs.getString("reference"));
                }, params.toArray());
        return new Page(rows, total == null ? 0 : total, summary);
    }
}
