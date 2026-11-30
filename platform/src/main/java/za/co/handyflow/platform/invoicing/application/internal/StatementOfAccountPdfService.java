package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * The statement of account as a PDF. Layout is {@code resources/documents/statement.html};
 * wording and sums are in {@link StatementDocumentModel}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StatementOfAccountPdfService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private java.time.ZoneId zone(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId); }

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }

    private final StatementOfAccountService statementService;
    private final TenantFacade              tenantFacade;
    private final DocumentRenderer          renderer;
    private final DocumentBrandingProvider  brandingProvider;

    public byte[] generateStatementPdf(TenantId tenantId, UUID customerId, LocalDate from, LocalDate to) {
        var s = statementService.buildStatement(tenantId, customerId, from, to);
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        var facts = new StatementDocumentModel.Facts(s.customerName(), s.customerEmail(), s.periodFrom(), s.periodTo(),
                s.current(), s.days1to30(), s.days31to60(), s.days61to90(), s.days90plus(),
                s.totalBilled(), s.totalPaid(), s.totalCredited(), s.totalOutstanding(),
                s.lines().stream()
                        .map(l -> new StatementDocumentModel.LineFacts(l.invoiceNumber(), l.issuedDate(), l.dueDate(),
                                l.dueDateEstimated(), l.daysOverdue(), l.total(), l.amountPaid(), l.creditedTotal(), l.balance()))
                        .toList(),
                new StatementDocumentModel.LedgerFacts(s.ledger().opening(),
                        s.ledger().rows().stream()
                                .map(r -> new StatementDocumentModel.LedgerRowFacts(r.date(), r.kind().label, r.ref(), r.description(), r.debit(), r.credit(), r.balance()))
                                .toList(),
                        s.ledger().closing(), s.ledgerReconciles()));
        var doc = StatementDocumentModel.build(facts, tenant, today(tenantId));
        return renderer.pdf("statement", Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId)));
    }
}
