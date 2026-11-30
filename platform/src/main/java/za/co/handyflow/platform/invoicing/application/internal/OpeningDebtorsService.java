package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsRules.Checked;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsRules.Row;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceLineItem;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Brings customers' unpaid invoices over from the previous system. Each becomes an ISSUED invoice with its original number and dates and
 * one line for the amount still owing, with no VAT (it was declared in the period it was raised). No InvoiceIssuedEvent is published, so
 * nothing is posted to the ledger: the opening balance belongs in the accounting opening journal.
 */
@Service
@RequiredArgsConstructor
public class OpeningDebtorsService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final InvoiceRepository invoiceRepo;
    private final CrmFacade crm;
    private final JdbcTemplate jdbc;

    public record Line(int line, String customer, String invoiceNumber, LocalDate invoiceDate, LocalDate dueDate, BigDecimal amount,
                       UUID customerId, String problem) {}

    public record Preview(List<Line> lines, long problems, BigDecimal total, boolean canImport) {}

    public record Done(UUID importId, int invoices, BigDecimal total) {}

    @Transactional(readOnly = true)
    public Preview preview(TenantId tenantId, List<Row> rows) {
        return build(tenantId, rows);
    }

    @Transactional
    public Done commit(TenantId tenantId, List<Row> rows, UUID userId) {
        // One import at a time per tenant, so two people cannot load the same list together.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> {}, "opening-debtors:" + tenantId.getValue());
        Preview p = build(tenantId, rows);
        if (!p.canImport()) throw new IllegalStateException(p.problems() + " rows have a problem. Fix them and try again.");

        UUID importId = UUID.randomUUID();
        jdbc.update("INSERT INTO inv_opening_import (id, tenant_id, created_by, invoice_count, total) VALUES (?, ?, ?, ?, ?)",
                importId, tenantId.getValue(), userId, p.lines().size(), p.total());
        for (Line l : p.lines()) {
            Invoice inv = Invoice.createDraft(tenantId, l.customerId(), l.invoiceNumber(), "Opening balance",
                    "Opening balance brought forward from the previous system.", null);
            inv.addLineItem(InvoiceLineItem.create(inv, tenantId, null, "Opening balance: invoice " + l.invoiceNumber() + " of " + l.invoiceDate(),
                    "each", BigDecimal.ONE, l.amount(), BigDecimal.ZERO, 0));
            inv.recalculateTotals();
            inv.markIssued(l.dueDate());
            Invoice saved = invoiceRepo.saveAndFlush(inv);
            // markIssued stamps "now"; the invoice was issued on its original date, which ageing reports read.
            jdbc.update("UPDATE invoices SET issued_at = ? WHERE id = ? AND tenant_id = ?",
                    Timestamp.valueOf(l.invoiceDate().atStartOfDay()), saved.getId(), tenantId.getValue());
            jdbc.update("INSERT INTO inv_opening_invoice (tenant_id, invoice_id, import_id) VALUES (?, ?, ?)",
                    tenantId.getValue(), saved.getId(), importId);
        }
        return new Done(importId, p.lines().size(), p.total());
    }

    private Preview build(TenantId tenantId, List<Row> rows) {
        String listProblem = OpeningDebtorsRules.listProblem(rows);
        if (listProblem != null) throw new IllegalArgumentException(listProblem);
        Set<String> existing = new HashSet<>(jdbc.queryForList(
                "SELECT invoice_number FROM invoices WHERE tenant_id = ?", String.class, tenantId.getValue()));
        LocalDate today = LocalDate.now(SAST);
        List<Checked> checked = OpeningDebtorsRules.check(rows, today, existing);
        Map<String, List<CustomerSummary>> byName = new java.util.HashMap<>();
        List<Line> lines = new ArrayList<>();
        for (Checked c : checked) {
            UUID customerId = null;
            String problem = c.problem();
            if (problem == null) {
                List<CustomerSummary> found = byName.computeIfAbsent(c.customer().toLowerCase(java.util.Locale.ROOT),
                        k -> crm.findCustomersByExactName(tenantId, c.customer()));
                if (found.isEmpty()) problem = "No customer called \"" + c.customer() + "\". Add the customer first, or fix the name.";
                else if (found.size() > 1) problem = "More than one customer is called \"" + c.customer() + "\"";
                else customerId = found.get(0).id();
            }
            lines.add(new Line(c.line(), c.customer(), c.invoiceNumber(), c.invoiceDate(), c.dueDate(), c.amount(), customerId, problem));
        }
        long bad = lines.stream().filter(l -> l.problem() != null).count();
        BigDecimal total = lines.stream().filter(l -> l.amount() != null).map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Preview(lines, bad, total, bad == 0 && !lines.isEmpty());
    }
}
