package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListRules.Filter;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListRules.Summary;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The invoice list narrowed by status, customer, dates or text, and its headline totals, both over every invoice of the company. */
@Service
@RequiredArgsConstructor
public class InvoiceListService {

    private static final int MAX_PAGE = 200;

    private final JdbcTemplate jdbc;
    private final InvoiceQueryService queryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    @Transactional(readOnly = true)
    public Page<InvoiceResponse> list(TenantId tenantId, Filter filter, Pageable pageable) {
        var where = InvoiceListRules.where(tenantId.getValue(), filter, BusinessCalendar.zoneOf(calendar, tenantId));
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM invoices WHERE " + where.sql(), Long.class, where.params().toArray());
        int size = Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE));
        var order = pageable.getSort().stream().findFirst();
        String orderBy = InvoiceListRules.orderBy(order.map(o -> o.getProperty()).orElse(null), order.map(o -> o.isAscending()).orElse(false));
        List<Object> params = new ArrayList<>(where.params());
        params.add(size);
        params.add(pageable.getPageNumber() * (long) size);
        List<UUID> ids = jdbc.queryForList("SELECT id FROM invoices WHERE " + where.sql() + orderBy + " LIMIT ? OFFSET ?", UUID.class, params.toArray());
        return new PageImpl<>(queryService.getInvoicesByIds(tenantId, ids), pageable, total == null ? 0 : total);
    }

    @Transactional(readOnly = true)
    public Summary summary(TenantId tenantId) {
        var rows = jdbc.query("""
                SELECT status, COUNT(*) AS n, COALESCE(SUM(total), 0) AS total, COALESCE(SUM(amount_paid), 0) AS paid,
                       COALESCE(SUM(GREATEST(total - amount_paid - COALESCE(credited_amount, 0) - COALESCE(written_off_amount, 0), 0)), 0) AS balance
                FROM invoices WHERE tenant_id = ? AND deleted_at IS NULL GROUP BY status
                """, (rs, i) -> new InvoiceListRules.StatusRow(rs.getString("status"), rs.getLong("n"), rs.getBigDecimal("total"), rs.getBigDecimal("paid"),
                rs.getBigDecimal("balance")), tenantId.getValue());
        return InvoiceListRules.summarise(rows);
    }
}
