package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoice;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceLine;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceResult;
import za.co.handyflow.platform.projects.domain.model.ChangeOrder;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.repository.ChangeOrderRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Raises a DRAFT invoice for an approved change order at its price. It is never issued here: a person reviews and issues it in Invoicing.
 * The change order row is locked for the whole call and remembers the invoice, so two clicks cannot make two invoices.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeOrderInvoicingService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ChangeOrderRepository changeOrderRepo;
    private final ProjectRepository     projectRepo;
    private final InvoicingFacade       invoicing;

    @Transactional
    public ChangeOrder invoice(TenantId tenantId, UUID changeOrderId) {
        ChangeOrder co = changeOrderRepo.findByTenantAndIdForUpdate(tenantId.getValue(), changeOrderId)
                .orElseThrow(() -> new HandyFlowException("Change order not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        Project project = projectRepo.findByTenantAndId(tenantId.getValue(), co.getProjectId())
                .orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        BigDecimal price = co.effectivePrice();
        var refusal = ChangeInvoiceRules.check(co.getStatus(), co.hasOpenClientDispute(), price,
                project.getClientId() != null, co.getInvoiceId() != null);
        if (refusal.isPresent()) throw new HandyFlowException(refusal.get().message(), HttpStatus.CONFLICT, refusal.get().code());

        LocalDate today = LocalDate.now(SAST);
        var vat = invoicing.vatTreatment(tenantId, today);
        BigDecimal vatRate = vat.registered() && vat.ratePercent() != null ? vat.ratePercent() : BigDecimal.ZERO;
        DraftInvoiceResult made;
        try {
            made = invoicing.createDraftInvoice(tenantId, new DraftInvoice(project.getClientId(),
                    "Variation " + co.getChangeNumber() + " - " + project.getName(),
                    "Project " + project.getName() + ", change order " + co.getChangeNumber() + " revision " + co.getRevision(),
                    null,
                    List.of(new DraftInvoiceLine(ChangeInvoiceRules.lineDescription(co.getChangeNumber(), co.getRevision(), co.getTitle()),
                            "each", BigDecimal.ONE, price, vatRate))));
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException("The invoice could not be created: " + e.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY, "INVOICE_NOT_CREATED");
        }
        co.markInvoiced(made.id(), made.invoiceNumber());
        ChangeOrder saved = changeOrderRepo.save(co);
        log.info("Change order {} invoiced as draft {} for project={}", co.getChangeNumber(), made.invoiceNumber(), co.getProjectId());
        return saved;
    }
}
