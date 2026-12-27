package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceApprovalRules;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.SettingOverrides;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Approval before a large draft invoice is issued. The Issue button calls {@link #issue}: below the company's limit the invoice is
 * issued as before; from the limit upwards a request is made and someone with INVOICE_APPROVE (never the person who asked, unless
 * nobody else can) approves it, which issues the invoice in the same step.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceApprovalService {

    private final JdbcTemplate jdbc;
    private final InvoiceRepository invoiceRepo;
    private final InvoiceService invoiceService;
    private final StaffNotifier staffNotifier;

    public record Outcome(boolean issued, String message, InvoiceResponse invoice) {}
    public record View(String status, BigDecimal total, UUID requestedBy, Instant requestedAt, UUID decidedBy, Instant decidedAt, String reason) {}

    @Transactional(readOnly = true)
    public BigDecimal threshold(TenantId tenantId) {
        List<BigDecimal> rows = jdbc.query("SELECT invoice_threshold FROM inv_approval_settings WHERE tenant_id = ?",
                (rs, i) -> rs.getBigDecimal(1), tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The limit for one invoice: that of its branch when the branch has its own, which may be none at all, and otherwise the company's. */
    private BigDecimal thresholdFor(TenantId tenantId, UUID invoiceId) {
        UUID branch = overrides == null ? null : jdbc.query("SELECT branch_id FROM invoices WHERE tenant_id = ? AND id = ?", (rs, i) -> java.util.Optional.ofNullable(rs.getObject(1, UUID.class)), tenantId.getValue(), invoiceId)
                .stream().findFirst().flatMap(b -> b).orElse(null);
        BigDecimal company = threshold(tenantId);
        return branch == null ? company : SettingOverrides.pick(overrides.of(tenantId, ScopeFilter.Source.INVOICE_BRANCH, branch, InvoicingSettings.LIMIT), InvoicingSettings.LIMIT, company);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SettingOverrides overrides;

    @Transactional
    public BigDecimal setThreshold(TenantId tenantId, BigDecimal threshold, UUID by) {
        String problem = InvoiceApprovalRules.thresholdProblem(threshold);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_APPROVAL_LIMIT");
        BigDecimal clean = threshold == null ? null : threshold.setScale(2, java.math.RoundingMode.HALF_UP);
        jdbc.update("""
                INSERT INTO inv_approval_settings (tenant_id, invoice_threshold, updated_by) VALUES (?,?,?)
                ON CONFLICT (tenant_id) DO UPDATE SET invoice_threshold = EXCLUDED.invoice_threshold, updated_at = NOW(), updated_by = EXCLUDED.updated_by
                """, tenantId.getValue(), clean, by);
        return clean;
    }

    /** The Issue button: issues the invoice, or asks for approval when it is large. */
    @Transactional
    public Outcome issue(TenantId tenantId, UUID invoiceId, UUID by) {
        Invoice invoice = load(tenantId, invoiceId);
        BigDecimal limit = invoice.getStatus() == InvoiceStatus.DRAFT ? thresholdFor(tenantId, invoiceId) : null;   // only a draft is held back
        View v = view(tenantId, invoiceId);
        var action = InvoiceApprovalRules.onIssue(limit, invoice.getTotal(), v == null ? null : v.status(), v == null ? null : v.total());
        switch (action) {
            case ISSUE:
                return new Outcome(true, "Invoice issued", invoiceService.issueInvoice(tenantId, invoiceId));
            case WAIT:
                return new Outcome(false, "This invoice is already waiting for approval.", invoiceService.issueInvoiceView(tenantId, invoiceId));
            default:
                jdbc.update("""
                        INSERT INTO inv_invoice_approval (tenant_id, invoice_id, total, status, requested_by, requested_at, decided_by, decided_at, reason)
                        VALUES (?,?,?,'PENDING',?,NOW(),NULL,NULL,NULL)
                        ON CONFLICT (tenant_id, invoice_id) DO UPDATE SET total = EXCLUDED.total, status = 'PENDING', requested_by = EXCLUDED.requested_by,
                            requested_at = NOW(), decided_by = NULL, decided_at = NULL, reason = NULL
                        """, tenantId.getValue(), invoiceId, invoice.getTotal(), by);
                staffNotifier.notify(tenantId, NotificationType.INVOICE_APPROVAL_NEEDED,
                        "Invoice waiting for approval: " + invoice.getInvoiceNumber(),
                        "Invoice " + invoice.getInvoiceNumber() + " for R " + String.format(java.util.Locale.US, "%,.2f", invoice.getTotal()) + " needs approval before it is issued.",
                        "/invoices/" + invoiceId, invoiceId.toString());
                log.info("Invoice={} total={} sent for approval", invoice.getInvoiceNumber(), invoice.getTotal());
                return new Outcome(false, InvoiceApprovalRules.waitingMessage(limit), invoiceService.issueInvoiceView(tenantId, invoiceId));
        }
    }

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.ApprovalLimits limits;

    /** Approves and issues, in one step: if issuing fails (for example an incomplete tax invoice) the approval is not kept. */
    @Transactional
    public Outcome approve(TenantId tenantId, UUID invoiceId, UUID by) {
        Invoice invoice = load(tenantId, invoiceId);
        View v = requirePending(tenantId, invoiceId, by);
        if (invoice.getTotal().compareTo(v.total()) != 0)
            throw new HandyFlowException("The invoice was changed after approval was asked for. Ask again.", HttpStatus.CONFLICT, "INVOICE_CHANGED");
        if (limits != null) limits.require(tenantId, by, "INVOICE_APPROVE", invoice.getTotal());
        jdbc.update("UPDATE inv_invoice_approval SET status = 'APPROVED', decided_by = ?, decided_at = NOW() WHERE tenant_id = ? AND invoice_id = ?",
                by, tenantId.getValue(), invoiceId);
        InvoiceResponse issued = invoiceService.issueInvoice(tenantId, invoiceId);
        staffNotifier.notify(tenantId, NotificationType.INVOICE_APPROVAL_DECIDED, "Invoice approved: " + invoice.getInvoiceNumber(),
                "Invoice " + invoice.getInvoiceNumber() + " was approved and issued.", "/invoices/" + invoiceId, invoiceId.toString());
        return new Outcome(true, "Invoice approved and issued", issued);
    }

    @Transactional
    public Outcome reject(TenantId tenantId, UUID invoiceId, UUID by, String reason) {
        String why = InvoiceApprovalRules.rejectionProblem(reason);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        Invoice invoice = load(tenantId, invoiceId);
        requirePending(tenantId, invoiceId, by);
        jdbc.update("UPDATE inv_invoice_approval SET status = 'REJECTED', decided_by = ?, decided_at = NOW(), reason = ? WHERE tenant_id = ? AND invoice_id = ?",
                by, reason.trim(), tenantId.getValue(), invoiceId);
        staffNotifier.notify(tenantId, NotificationType.INVOICE_APPROVAL_DECIDED, "Invoice not approved: " + invoice.getInvoiceNumber(),
                "Invoice " + invoice.getInvoiceNumber() + " was not approved: " + reason.trim(), "/invoices/" + invoiceId, invoiceId.toString());
        return new Outcome(false, "Invoice not approved", invoiceService.issueInvoiceView(tenantId, invoiceId));
    }

    @Transactional(readOnly = true)
    public View view(TenantId tenantId, UUID invoiceId) {
        List<View> rows = jdbc.query("SELECT status, total, requested_by, requested_at, decided_by, decided_at, reason FROM inv_invoice_approval WHERE tenant_id = ? AND invoice_id = ?",
                (rs, i) -> new View(rs.getString(1), rs.getBigDecimal(2), rs.getObject(3, UUID.class),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant(), rs.getObject(5, UUID.class),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getString(7)), tenantId.getValue(), invoiceId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private View requirePending(TenantId tenantId, UUID invoiceId, UUID by) {
        View v = view(tenantId, invoiceId);
        long others = v == null || by == null ? 0 : otherApprovers(tenantId, by);
        String problem = InvoiceApprovalRules.decisionProblem(v == null ? null : v.status(), v == null ? null : v.requestedBy(), by, others);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INVOICE_NOT_APPROVABLE");
        return v;
    }

    private long otherApprovers(TenantId tenantId, UUID actor) {
        Long n = jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN role_permissions rp ON rp.role_id = ur.role_id
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name = 'INVOICE_APPROVE' AND u.id <> ?""",
                Long.class, tenantId.getValue(), actor);
        return n != null ? n : 0;
    }

    private Invoice load(TenantId tenantId, UUID invoiceId) {
        return invoiceRepo.findActiveByIdWithLineItems(tenantId, invoiceId).orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId.toString()));
    }
}
