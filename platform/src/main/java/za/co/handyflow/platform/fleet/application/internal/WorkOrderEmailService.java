package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.model.WorkOrder;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.domain.repository.WorkOrderRepository;
import za.co.handyflow.platform.invoicing.application.CustomerNoticeFacade;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Emails a work order's purchase order to the outside workshop, branded as the company, with the PDF attached. */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkOrderEmailService {

    private final WorkOrderRepository workOrderRepository;
    private final VehicleRepository vehicleRepository;
    private final JobCardPdfService jobCardPdfService;
    private final CustomerNoticeFacade notices;

    /**
     * Queues the purchase order for sending. The same rules as the PDF apply: the work order needs a supplier and must be approved.
     * Nothing is stored about the supplier's address; the person gives it each time.
     */
    @Transactional
    public void emailPurchaseOrder(TenantId tenantId, UUID workOrderId, String to) {
        if (!FleetEmails.looksLikeEmail(to)) throw new BusinessException("Enter the workshop's email address.");
        WorkOrder wo = workOrderRepository.findByTenantAndId(tenantId, workOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkOrder", workOrderId.toString()));
        byte[] pdf = jobCardPdfService.generatePurchaseOrder(tenantId, workOrderId);   // applies the supplier and approval rules
        Vehicle v = vehicleRepository.findActiveById(tenantId, wo.getVehicleId()).orElse(null);
        String company = notices.companyName(tenantId);

        String po = JobCardPdfService.purchaseOrderNumber(wo.getReferenceNumber());
        var in = new FleetEmails.PurchaseOrderIn(company == null ? "Your customer" : company, wo.getSupplier(), po,
                wo.getReferenceNumber(), v == null ? null : v.getRegistration(), v == null ? null : (v.getMake() + " " + v.getModel()).trim(),
                wo.getTitle(), wo.getQuotedAmount(), wo.getScheduledFor());
        boolean queued = notices.sendWithFiles(tenantId, to.trim(), FleetEmails.purchaseOrderSubject(in), FleetEmails.purchaseOrder(in),
                List.of(new EmailService.Attachment(po + ".pdf", pdf, "application/pdf")));
        if (!queued) throw new BusinessException("The email could not be queued. Check the address; it may have bounced before.");
        log.info("Purchase order emailed ref={} po={} tenant={}", wo.getReferenceNumber(), po, tenantId);
    }
}
