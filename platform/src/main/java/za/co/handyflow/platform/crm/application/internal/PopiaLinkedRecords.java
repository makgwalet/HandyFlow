package za.co.handyflow.platform.crm.application.internal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.crm.dto.PopiaExportDto.LinkedRecord;
import za.co.handyflow.platform.shared.TenantId;

/**
 * What other modules hold about a customer, for the data-subject export: a reference, status, amount and date for each quote,
 * invoice and booking. Read-only SQL, as the customer_360_summary view already does, because crm may not depend on invoicing or bookings.
 * Soft-deleted documents are included: the person is still entitled to know they exist.
 */
@Component
public class PopiaLinkedRecords {
    @PersistenceContext
    private EntityManager em;

    static final String SQL = """
            SELECT 'QUOTE' AS kind, quote_number AS reference, status, total, created_at AS happened_at
              FROM quotes WHERE tenant_id = :tenant AND customer_id = :customer
            UNION ALL
            SELECT 'INVOICE', invoice_number, status, total, created_at
              FROM invoices WHERE tenant_id = :tenant AND customer_id = :customer
            UNION ALL
            SELECT 'BOOKING', booking_number, status, NULL, CAST(booking_date AS timestamp)
              FROM bookings WHERE tenant_id = :tenant AND customer_id = :customer
            ORDER BY happened_at DESC
            """;

    @SuppressWarnings("unchecked")
    public List<LinkedRecord> forCustomer(TenantId tenantId, UUID customerId) {
        var rows = (List<Object[]>) em.createNativeQuery(SQL)
                .setParameter("tenant", tenantId.getValue())
                .setParameter("customer", customerId)
                .getResultList();
        var out = new ArrayList<LinkedRecord>(rows.size());
        for (Object[] r : rows) {
            out.add(new LinkedRecord((String) r[0], (String) r[1], (String) r[2],
                    r[3] == null ? null : new BigDecimal(r[3].toString()),
                    r[4] == null ? null : toInstant(r[4])));
        }
        return out;
    }

    private static Instant toInstant(Object v) {
        if (v instanceof Instant i) return i;
        if (v instanceof Timestamp t) return t.toInstant();
        if (v instanceof java.time.LocalDateTime l) return l.atZone(za.co.handyflow.platform.shared.BusinessTime.DEFAULT_ZONE).toInstant();
        return Instant.parse(v.toString());
    }
}
