package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.invoicing.dto.InvoiceDocumentRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One invoice per chosen customer from one template. Deliberately not a single transaction: each invoice is saved on its own, so a customer
 * who fails does not undo the others, and a run that is cut short keeps what it did. The run key makes a repeat of the same request return
 * the earlier result instead of billing everyone twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingRunService {

    private final JdbcTemplate jdbc;
    private final InvoiceComposeService compose;
    private final InvoiceApprovalService approval;
    private final CrmFacade crmFacade;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    public record Request(UUID runKey, String title, String notes, UUID branchId, boolean issue, List<UUID> customerIds, List<AddLineItemRequest> lines) {}
    public record Item(UUID customerId, String customerName, UUID invoiceId, String status, String error) {}
    public record Result(UUID runId, boolean repeated, boolean finished, int requested, int created, int issued, int held, int failed, List<Item> items) {}

    public Result run(TenantId tenantId, UUID userId, Request req) {
        List<UUID> customers = BillingRunRules.distinct(req.customerIds());
        String problem = BillingRunRules.problem(req.runKey(), req.title(), customers, req.lines() == null ? 0 : req.lines().size());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "VALIDATION");

        UUID runId = UUID.randomUUID();
        int inserted = jdbc.update("INSERT INTO inv_billing_run (id, tenant_id, run_key, title, issue, requested, created_by) VALUES (?,?,?,?,?,?,?) ON CONFLICT (tenant_id, run_key) DO NOTHING",
                runId, tenantId.getValue(), req.runKey(), req.title().trim(), req.issue(), customers.size(), userId);
        if (inserted == 0) return existing(tenantId, req.runKey());

        LocalDate today = za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId);
        List<Item> items = new ArrayList<>();
        int created = 0, issued = 0, held = 0, failed = 0;
        for (UUID customerId : customers) {
            String name = null;
            UUID invoiceId = null;
            String status;
            String error = null;
            try {
                var customer = crmFacade.findCustomerById(tenantId, customerId).orElse(null);
                if (customer == null) throw new IllegalArgumentException("Customer not found");
                name = customer.name();
                var doc = new InvoiceDocumentRequest(customerId, BillingRunRules.title(req.title(), name, today), req.notes(), null, null, null, null, null,
                        req.lines(), req.branchId());
                invoiceId = compose.create(tenantId, doc).id();
                created++;
                status = BillingRunRules.DRAFT;
                if (req.issue()) {
                    try {
                        var outcome = approval.issue(tenantId, invoiceId, userId);
                        if (outcome.issued()) { status = BillingRunRules.ISSUED; issued++; }
                        else { status = BillingRunRules.HELD; held++; error = outcome.message(); }
                    } catch (RuntimeException e) {
                        error = "Created as a draft but not issued: " + BillingRunRules.errorText(e);
                    }
                }
            } catch (RuntimeException e) {
                status = BillingRunRules.FAILED;
                error = BillingRunRules.errorText(e);
                failed++;
                log.warn("Billing run {}: customer {} not billed: {}", runId, customerId, error);
            }
            jdbc.update("INSERT INTO inv_billing_run_item (run_id, customer_id, invoice_id, status, error) VALUES (?,?,?,?,?)",
                    runId, customerId, invoiceId, status, error == null ? null : error.substring(0, Math.min(300, error.length())));
            items.add(new Item(customerId, name, invoiceId, status, error));
        }
        jdbc.update("UPDATE inv_billing_run SET created = ?, issued = ?, held = ?, failed = ?, finished_at = NOW() WHERE id = ?", created, issued, held, failed, runId);
        return new Result(runId, false, true, customers.size(), created, issued, held, failed, items);
    }

    /** The result of a run that already happened (same key), or a refusal while it is still going. */
    public Result existing(TenantId tenantId, UUID runKey) {
        var rows = jdbc.queryForList("SELECT id, requested, created, issued, held, failed, finished_at FROM inv_billing_run WHERE tenant_id = ? AND run_key = ?", tenantId.getValue(), runKey);
        if (rows.isEmpty()) throw new HandyFlowException("Billing run not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        var r = rows.get(0);
        if (r.get("finished_at") == null)
            throw new HandyFlowException("This run is still going or was cut short. Check the invoices list before starting another.", HttpStatus.CONFLICT, "RUN_NOT_FINISHED");
        UUID id = (UUID) r.get("id");
        return new Result(id, true, true, (Integer) r.get("requested"), (Integer) r.get("created"), (Integer) r.get("issued"), (Integer) r.get("held"), (Integer) r.get("failed"), items(tenantId, id));
    }

    public List<Item> items(TenantId tenantId, UUID runId) {
        return jdbc.query("SELECT i.customer_id, c.name, i.invoice_id, i.status, i.error FROM inv_billing_run_item i JOIN inv_billing_run r ON r.id = i.run_id "
                        + "LEFT JOIN customers c ON c.id = i.customer_id AND c.tenant_id = r.tenant_id WHERE i.run_id = ? AND r.tenant_id = ? ORDER BY c.name",
                (rs, n) -> new Item(rs.getObject("customer_id", UUID.class), rs.getString("name"), rs.getObject("invoice_id", UUID.class), rs.getString("status"), rs.getString("error")),
                runId, tenantId.getValue());
    }
}
