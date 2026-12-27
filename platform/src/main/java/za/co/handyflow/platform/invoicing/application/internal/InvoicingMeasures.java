package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.application.OwedByCustomers;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Good;
import za.co.handyflow.platform.shared.Measure.Kind;
import za.co.handyflow.platform.shared.Measure.Period;
import za.co.handyflow.platform.shared.Measure.Scope;
import za.co.handyflow.platform.shared.Measure.Shown;
import za.co.handyflow.platform.shared.Measure.Sum;
import za.co.handyflow.platform.shared.Measure.Unit;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The Invoicing measures. Audit tab 7 has no line for Invoicing; these six are our proposal. A person who may see some branches sees those branches in every one of them. */
@Component
@RequiredArgsConstructor
public class InvoicingMeasures implements MeasureSource {

    private static final String READ = "INVOICE_READ";
    private static final String BRANCH = "COALESCE(b.name, 'Main')";

    private final BranchService branches;

    @Override
    public Set<UUID> places(TenantId tenant, UUID person, Measure measure) { return MeasureSource.limit(branches.allowedBranchIds(tenant, person)); }

    private static String client(String t) { return OwedByCustomers.client(t); }

    @Override
    public List<Measure> measures() {
        String issued = "SELECT 1 FROM invoices i WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND i.issued_at IS NOT NULL AND {in:i.branch_id}";
        return List.of(
                new Measure("invoicing.overdue", "Overdue invoices").question("Who should have paid us by now?").rank(12)
                        .is(Kind.OPERATIONAL, Unit.MONEY, Period.NOW, Scope.BRANCH, Sum.A, Good.LESS).needs(READ).oldestFirst().screen("/invoices")
                        .source("Invoices past their due date", "What is still owed after payments, credit notes and write-offs, VAT included")
                        .parts("Age", OwedByCustomers.LATE).rows(OwedByCustomers.records(true)).recorded(issued, "No data yet. Send your first invoice")
                        .column("due", "Due", Shown.DAY).column("number", "Invoice", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("late", "Days late", Shown.NUMBER).column("total", "Total", Shown.MONEY).column("balance", "Still owed", Shown.MONEY),

                new Measure("invoicing.sales", "Sales").question("How much did we sell?").rank(22)
                        .is(Kind.FINANCIAL, Unit.MONEY, Period.RANGE, Scope.BRANCH, Sum.A, Good.MORE).needs(READ).heavy().screen("/invoices")
                        .source("Invoices sent, less credit notes", "Amounts without VAT, on the day of the invoice or credit note. Drafts and cancelled invoices do not count")
                        .parts("Branch")
                        .rows("""
                            SELECT i.id::text AS row_id, (i.issued_at::timestamptz AT TIME ZONE :zone)::date AS day, i.branch_id AS place, %s AS part, i.subtotal AS a, NULL::numeric AS b, '/invoices/' || i.id AS link,
                                   'Invoice' AS what, i.invoice_number AS number, %s AS customer, i.subtotal AS amount, i.vat_total AS vat
                              FROM invoices i LEFT JOIN customers c ON c.id = i.customer_id LEFT JOIN inv_branch b ON b.id = i.branch_id
                             WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND i.issued_at >= :start AND i.issued_at < :end AND i.status NOT IN ('DRAFT', 'CANCELLED')
                            UNION ALL
                            SELECT n.id::text, (n.issued_at AT TIME ZONE :zone)::date, i.branch_id, %s, -n.subtotal, NULL::numeric, '/invoices/' || i.id,
                                   'Credit note', n.credit_note_number, %s, -n.subtotal, -n.vat_total
                              FROM credit_notes n JOIN invoices i ON i.id = n.invoice_id AND i.tenant_id = n.tenant_id LEFT JOIN customers c ON c.id = i.customer_id LEFT JOIN inv_branch b ON b.id = i.branch_id
                             WHERE n.tenant_id = :tenant AND n.status = 'ISSUED' AND n.issued_at >= :start AND n.issued_at < :end""".formatted(BRANCH, client("i"), BRANCH, client("i")))
                        .recorded(issued + " AND i.issued_at < :end", "No data yet. Send your first invoice")
                        .column("what", "What", Shown.TEXT).column("number", "Number", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("part", "Branch", Shown.TEXT).column("amount", "Without VAT", Shown.MONEY).column("vat", "VAT", Shown.MONEY),

                new Measure("invoicing.quotes-waiting", "Quotes waiting").question("Which quotes has the customer not answered?").rank(32)
                        .is(Kind.OPERATIONAL, Unit.MONEY, Period.NOW, Scope.BRANCH, Sum.A, Good.NEITHER).needs(READ).oldestFirst().screen("/quotes")
                        .source("Quotes that were sent and are still valid", "Their amounts without VAT, added up")
                        .parts("Opened")
                        .rows("""
                            SELECT q.id::text AS row_id, (COALESCE(q.sent_at, q.created_at)::timestamptz AT TIME ZONE :zone)::date AS day, q.branch_id AS place, CASE WHEN q.first_viewed_at IS NULL THEN 'Not opened yet' ELSE 'Opened by the customer' END AS part,
                                   q.subtotal AS a, NULL::numeric AS b, '/quotes/' || q.id AS link,
                                   (COALESCE(q.sent_at, q.created_at)::timestamptz AT TIME ZONE :zone)::date AS sent, q.quote_number AS number, %s AS customer, (q.expires_at::timestamptz AT TIME ZONE :zone)::date AS valid_until, q.subtotal AS amount
                              FROM quotes q LEFT JOIN customers c ON c.id = q.customer_id
                             WHERE q.tenant_id = :tenant AND q.deleted_at IS NULL AND q.status = 'SENT' AND (q.expires_at IS NULL OR q.expires_at >= :now)""".formatted(client("q")))
                        .recorded("SELECT 1 FROM quotes q WHERE q.tenant_id = :tenant AND q.deleted_at IS NULL AND q.status <> 'DRAFT' AND {in:q.branch_id}", "No data yet. Send your first quote")
                        .column("sent", "Sent", Shown.DAY).column("number", "Quote", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("part", "Opened", Shown.TEXT).column("valid_until", "Valid until", Shown.DAY).column("amount", "Without VAT", Shown.MONEY),

                new Measure("invoicing.days-to-pay", "Days to get paid").question("How long do customers take to pay us?").rank(43)
                        .is(Kind.MANAGEMENT, Unit.DAYS, Period.RANGE, Scope.BRANCH, Sum.A_PER_B, Good.LESS).needs(READ).screen("/invoices")
                        .source("Invoices that were paid in full in the period", "The average number of days from sending the invoice to the last payment")
                        .parts("Branch")
                        .rows("""
                            SELECT i.id::text AS row_id, (i.paid_at::timestamptz AT TIME ZONE :zone)::date AS day, i.branch_id AS place, %s AS part,
                                   GREATEST((i.paid_at::timestamptz AT TIME ZONE :zone)::date - (i.issued_at::timestamptz AT TIME ZONE :zone)::date, 0)::numeric AS a, 1::numeric AS b, '/invoices/' || i.id AS link,
                                   (i.paid_at::timestamptz AT TIME ZONE :zone)::date AS paid, i.invoice_number AS number, %s AS customer, (i.issued_at::timestamptz AT TIME ZONE :zone)::date AS sent,
                                   GREATEST((i.paid_at::timestamptz AT TIME ZONE :zone)::date - (i.issued_at::timestamptz AT TIME ZONE :zone)::date, 0) AS days, i.total AS total
                              FROM invoices i LEFT JOIN customers c ON c.id = i.customer_id LEFT JOIN inv_branch b ON b.id = i.branch_id
                             WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND i.status IN ('PAID', 'OVERPAID') AND i.issued_at IS NOT NULL AND i.paid_at >= :start AND i.paid_at < :end""".formatted(BRANCH, client("i")))
                        .recorded("SELECT 1 WHERE FALSE", "No data yet. No invoice was paid in full in this period")
                        .column("paid", "Paid", Shown.DAY).column("number", "Invoice", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("sent", "Sent", Shown.DAY).column("days", "Days", Shown.NUMBER).column("total", "Total", Shown.MONEY),

                new Measure("invoicing.given-back", "Credit notes and write-offs").question("How much did we give back or write off?").rank(44)
                        .is(Kind.COMPLIANCE, Unit.MONEY, Period.RANGE, Scope.BRANCH, Sum.A, Good.LESS).needs(READ).screen("/credit-notes")
                        .source("Credit notes that were issued and write-offs that were approved", "Credit notes without VAT; write-offs less the VAT that is claimed back")
                        .parts("What")
                        .rows("""
                            SELECT n.id::text AS row_id, (n.issued_at AT TIME ZONE :zone)::date AS day, i.branch_id AS place, 'Credit notes' AS part, n.subtotal AS a, NULL::numeric AS b, '/invoices/' || i.id AS link,
                                   (n.issued_at AT TIME ZONE :zone)::date AS given, n.credit_note_number AS number, i.invoice_number AS invoice, %s AS customer, n.reason AS reason, n.subtotal AS amount
                              FROM credit_notes n JOIN invoices i ON i.id = n.invoice_id AND i.tenant_id = n.tenant_id LEFT JOIN customers c ON c.id = i.customer_id
                             WHERE n.tenant_id = :tenant AND n.status = 'ISSUED' AND n.issued_at >= :start AND n.issued_at < :end
                            UNION ALL
                            SELECT w.id::text, w.written_off_on, i.branch_id, 'Write-offs', w.amount - w.vat_amount, NULL::numeric, '/invoices/' || i.id, w.written_off_on, 'Write-off ' || w.seq, i.invoice_number, %s, w.reason, w.amount - w.vat_amount
                              FROM invoice_write_offs w JOIN invoices i ON i.id = w.invoice_id AND i.tenant_id = w.tenant_id LEFT JOIN customers c ON c.id = i.customer_id
                             WHERE w.tenant_id = :tenant AND w.status = 'APPROVED' AND w.written_off_on BETWEEN :from AND :to""".formatted(client("i"), client("i")))
                        .recorded(issued + " AND i.issued_at < :end", "No data yet. Send your first invoice")
                        .column("given", "Day", Shown.DAY).column("part", "What", Shown.TEXT).column("number", "Number", Shown.TEXT).column("invoice", "Invoice", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("reason", "Reason", Shown.TEXT).column("amount", "Amount", Shown.MONEY),

                new Measure("invoicing.approvals-waiting", "Waiting for approval").question("Which invoices, credit notes and write-offs need a decision?").rank(13)
                        .is(Kind.OPERATIONAL, Unit.COUNT, Period.NOW, Scope.BRANCH, Sum.COUNT, Good.LESS).needs(READ).oldestFirst().screen("/invoices")
                        .source("Invoices above the approval limit, credit notes and write-offs", "Requests that nobody has approved or rejected")
                        .parts("What")
                        .rows("""
                            SELECT 'i' || p.invoice_id AS row_id, (p.requested_at::timestamptz AT TIME ZONE :zone)::date AS day, i.branch_id AS place, 'Invoices' AS part, p.total AS a, NULL::numeric AS b, '/invoices/' || i.id AS link,
                                   (p.requested_at::timestamptz AT TIME ZONE :zone)::date AS asked, i.invoice_number AS number, %1$s AS customer, p.total AS amount
                              FROM inv_invoice_approval p JOIN invoices i ON i.id = p.invoice_id AND i.tenant_id = p.tenant_id AND i.deleted_at IS NULL AND i.status = 'DRAFT' LEFT JOIN customers c ON c.id = i.customer_id
                             WHERE p.tenant_id = :tenant AND p.status = 'PENDING'
                            UNION ALL
                            SELECT 'c' || n.id, (n.created_at AT TIME ZONE :zone)::date, i.branch_id, 'Credit notes', n.total, NULL::numeric, '/invoices/' || i.id, (n.created_at AT TIME ZONE :zone)::date, n.credit_note_number, %1$s, n.total
                              FROM credit_notes n JOIN invoices i ON i.id = n.invoice_id AND i.tenant_id = n.tenant_id LEFT JOIN customers c ON c.id = i.customer_id
                             WHERE n.tenant_id = :tenant AND n.status = 'PENDING_APPROVAL'
                            UNION ALL
                            SELECT 'w' || w.id, (w.requested_at AT TIME ZONE :zone)::date, i.branch_id, 'Write-offs', w.amount, NULL::numeric, '/invoices/' || i.id, (w.requested_at AT TIME ZONE :zone)::date, i.invoice_number, %1$s, w.amount
                              FROM invoice_write_offs w JOIN invoices i ON i.id = w.invoice_id AND i.tenant_id = w.tenant_id LEFT JOIN customers c ON c.id = i.customer_id
                             WHERE w.tenant_id = :tenant AND w.status = 'REQUESTED'""".formatted(client("i")))
                        .recorded("SELECT 1 FROM invoices i WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND {in:i.branch_id}", "No data yet. Make your first invoice")
                        .column("asked", "Asked on", Shown.DAY).column("part", "What", Shown.TEXT).column("number", "Number", Shown.TEXT).column("customer", "Customer", Shown.TEXT).column("amount", "Amount", Shown.MONEY));
    }
}
