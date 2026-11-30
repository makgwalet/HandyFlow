package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceLineItem;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Hours a retainer's client used beyond the committed hours become a DRAFT invoice at the retainer's hourly rate, for a person to review
 * and issue. Hours already on a live overage invoice are not billed again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetainerOverageService {

    private final InvoiceRepository invoiceRepo;
    private final InvoiceNumberGenerator numberGenerator;
    private final DocumentVatPolicy vatPolicy;
    private final InvoiceQueryService queryService;
    private final JdbcTemplate jdbc;

    public record Made(UUID invoiceId, String invoiceNumber, String status, BigDecimal hours, BigDecimal total) {}

    public record View(UUID retainerId, BigDecimal committed, BigDecimal consumed, BigDecimal billed, BigDecimal unbilled, BigDecimal ratePerHour,
                       BigDecimal amountExVat, String problem, List<Made> invoices) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenantId, UUID retainerId) {
        Invoice r = find(tenantId, retainerId);
        return build(tenantId, r);
    }

    @Transactional
    public InvoiceResponse create(TenantId tenantId, UUID retainerId, UUID userId) {
        // One at a time per retainer, so two people clicking together cannot bill the same hours twice.
        jdbc.queryForList("SELECT id FROM invoices WHERE id = ? AND tenant_id = ? FOR UPDATE", UUID.class, retainerId, tenantId.getValue());
        Invoice r = find(tenantId, retainerId);
        View v = build(tenantId, r);
        if (v.problem() != null) throw new IllegalStateException(v.problem());

        Invoice inv = Invoice.createDraft(tenantId, r.getCustomerId(), numberGenerator.next(tenantId), RetainerOverageRules.title(r.getTitle()),
                "Hours used beyond the retainer " + r.getInvoiceNumber() + ".", null);
        inv.editDraft(r.getCustomerId(), inv.getTitle(), inv.getNotes(), r.getWalkinClientName(), r.getWalkinClientEmail(), r.getWalkinClientPhone());
        inv.setWalkinClientAddress(r.getWalkinClientAddress());
        String description = RetainerOverageRules.description(v.unbilled(), v.committed(), r.getInvoiceNumber());
        BigDecimal vat = vatPolicy.rateFor(tenantId, new AddLineItemRequest(null, description, "hours", v.unbilled(), v.ratePerHour(), null));
        inv.addLineItem(InvoiceLineItem.create(inv, tenantId, null, description, "hours", v.unbilled(), v.ratePerHour(), vat, 0));
        inv.recalculateTotals();
        invoiceRepo.save(inv);
        jdbc.update("INSERT INTO inv_retainer_overage (id, tenant_id, retainer_invoice_id, overage_invoice_id, hours, rate, created_by) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), tenantId.getValue(), retainerId, inv.getId(), v.unbilled(), v.ratePerHour(), userId);
        log.info("Created overage draft invoice={} for retainer={} hours={} rate={} by={}", inv.getInvoiceNumber(), r.getInvoiceNumber(), v.unbilled(), v.ratePerHour(), userId);
        return queryService.getInvoice(tenantId, inv.getId());
    }

    private Invoice find(TenantId tenantId, UUID id) {
        return invoiceRepo.findActiveByIdWithLineItems(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Invoice", id.toString()));
    }

    private View build(TenantId tenantId, Invoice r) {
        BigDecimal billed = jdbc.queryForObject(RetainerOverageRules.BILLED_SQL, BigDecimal.class, tenantId.getValue(), r.getId());
        BigDecimal unbilled = RetainerOverageRules.unbilled(r.getCommittedHours(), r.getHoursConsumed(), billed);
        String problem = RetainerOverageRules.problem(r.getInvoiceType() == null ? null : r.getInvoiceType().name(), r.getStatus().name(), r.getRatePerHour(), unbilled);
        List<Made> made = jdbc.query("SELECT i.id, i.invoice_number, i.status, o.hours, i.total FROM inv_retainer_overage o "
                        + "JOIN invoices i ON i.id = o.overage_invoice_id AND i.tenant_id = o.tenant_id "
                        + "WHERE o.tenant_id = ? AND o.retainer_invoice_id = ? AND i.deleted_at IS NULL ORDER BY o.created_at",
                (rs, n) -> new Made(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), tenantId.getValue(), r.getId());
        return new View(r.getId(), r.getCommittedHours(), r.getHoursConsumed(), billed, unbilled, r.getRatePerHour(),
                RetainerOverageRules.amountExVat(unbilled, r.getRatePerHour()), problem, made);
    }
}
