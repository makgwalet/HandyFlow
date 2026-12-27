package za.co.handyflow.platform.invoicing.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.application.internal.BranchService;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsRules;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.UUID;

/** The invoices that customers still have to pay, for the measures of Invoicing and of Accounting: one text, so that both say the same. */
@Component
@RequiredArgsConstructor
public class OwedByCustomers {

    static final String[] BANDS = {"1 to 30 days late", "31 to 60 days late", "61 to 90 days late", "More than 90 days late"};
    /** The ages, the youngest first. */
    public static final String[] LATE = BANDS, ALL = {"Not due yet", BANDS[0], BANDS[1], BANDS[2], BANDS[3]};

    private final BranchService branches;

    /** The branches that a person is limited to in Invoicing. Empty: no limit. */
    public Collection<UUID> branches(TenantId tenant, UUID person) { return branches.allowedBranchIds(tenant, person); }

    /** The name of the customer c, or of the walk-in client on the document. */
    public static String client(String t) { return "COALESCE(c.name, NULLIF(TRIM(" + t + ".walkin_client_name), ''), 'Walk-in client')"; }

    /** What is owed, by age, as the records of a measure ({@code shared.Measure}). The same balance and the same statuses as the Debtors page. */
    public static String records(boolean lateOnly) {
        return """
                SELECT i.id::text AS row_id, COALESCE(i.due_date, (i.issued_at::timestamptz AT TIME ZONE :zone)::date, (i.created_at::timestamptz AT TIME ZONE :zone)::date) AS day, i.branch_id AS place,
                       CASE WHEN COALESCE(:today - i.due_date, 0) <= 0 THEN 'Not due yet' WHEN :today - i.due_date <= 30 THEN '%s' WHEN :today - i.due_date <= 60 THEN '%s' WHEN :today - i.due_date <= 90 THEN '%s' ELSE '%s' END AS part,
                       i.balance AS a, NULL::numeric AS b, '/invoices/' || i.id AS link,
                       i.invoice_number AS number, %s AS customer, i.due_date AS due, GREATEST(:today - i.due_date, 0) AS late, i.total AS total, i.balance AS balance
                  FROM (SELECT x.*, %s AS balance FROM invoices x WHERE x.tenant_id = :tenant AND x.deleted_at IS NULL AND x.status IN ('%s')) i LEFT JOIN customers c ON c.id = i.customer_id
                 WHERE i.balance > 0%s""".formatted(BANDS[0], BANDS[1], BANDS[2], BANDS[3], client("i"), DebtorsRules.BALANCE, String.join("', '", DebtorsRules.OPEN_STATUSES), lateOnly ? " AND i.due_date < :today" : "");
    }
}
