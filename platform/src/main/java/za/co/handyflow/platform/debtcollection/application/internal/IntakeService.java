package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeRules.Inv;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeRules.Suggestion;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lists customers with overdue invoices and no collection case, for staff to review and open. It opens nothing itself:
 * a case is still opened by a person, with the existing "open for customer" action.
 */
@Service
@RequiredArgsConstructor
public class IntakeService {

    static final int MAX_ROWS = 200;

    private final InvoicingFacade invoicingFacade;
    private final CrmFacade crmFacade;
    private final JdbcTemplate jdbc;

    public record Row(UUID customerId, String customerName, int overdueCount, BigDecimal overdueOwed, int oldestDaysOverdue, BigDecimal allOutstanding) {}

    public record Overview(List<Row> rows, int totalCustomers, boolean truncated, int walkInInvoices, int noDueDate) {}

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, int minDaysOverdue, BigDecimal minBalance) {
        List<Inv> invoices = invoicingFacade.findOutstandingInvoices(tenantId).stream()
                .map(i -> new Inv(i.id(), i.customerId(), i.dueDate(),
                        (i.total() == null ? BigDecimal.ZERO : i.total()).subtract(i.settled())))
                .toList();
        UUID t = tenantId.getValue();
        Set<UUID> onCases = new HashSet<>(jdbc.query("""
                SELECT ci.invoice_id FROM debtcollection_case_invoices ci JOIN debtcollection_cases c ON c.id = ci.case_id
                 WHERE c.tenant_id = ? AND c.deleted_at IS NULL AND c.status <> 'CLOSED'""", (rs, i) -> rs.getObject(1, UUID.class), t));
        Set<UUID> withCase = new HashSet<>(jdbc.query("""
                SELECT DISTINCT customer_id FROM debtcollection_cases
                 WHERE tenant_id = ? AND customer_id IS NOT NULL AND deleted_at IS NULL AND status <> 'CLOSED'""", (rs, i) -> rs.getObject(1, UUID.class), t));
        IntakeRules.Result r = IntakeRules.suggest(invoices, LocalDate.now(), minDaysOverdue, minBalance, onCases, withCase);
        List<Suggestion> shown = r.suggestions().stream().limit(MAX_ROWS).toList();
        List<Row> rows = shown.stream().map(s -> new Row(s.customerId(),
                crmFacade.findCustomerById(tenantId, s.customerId()).map(c -> c.name()).orElse("(customer not found)"),
                s.overdueCount(), s.overdueOwed(), s.oldestDaysOverdue(), s.allOutstanding())).toList();
        return new Overview(rows, r.suggestions().size(), r.suggestions().size() > shown.size(), r.walkInInvoices(), r.noDueDate());
    }
}
