package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Technician;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.model.WorkOrder;
import za.co.handyflow.platform.fleet.domain.model.WorkOrderLine;
import za.co.handyflow.platform.fleet.domain.repository.TechnicianRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.domain.repository.WorkOrderRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The workshop job card PDF for a work order, in the company's branding. Layout: {@code documents/fleet-job-card.html}. */
@Service
@RequiredArgsConstructor
public class JobCardPdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final WorkOrderRepository workOrderRepository;
    private final VehicleRepository vehicleRepository;
    private final TechnicianRepository technicianRepository;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID workOrderId) {
        return build(tenantId, workOrderId, false);
    }

    /** The purchase order sent to an outside workshop. Only for an approved work order that has a supplier. */
    @Transactional(readOnly = true)
    public byte[] generatePurchaseOrder(TenantId tenantId, UUID workOrderId) {
        return build(tenantId, workOrderId, true);
    }

    /** PO-2026-0377 for WO-2026-0377: one purchase order per work order, so no extra numbering table. */
    static String purchaseOrderNumber(String workOrderRef) {
        return workOrderRef != null && workOrderRef.startsWith("WO-") ? "PO-" + workOrderRef.substring(3) : "PO-" + workOrderRef;
    }

    private byte[] build(TenantId tenantId, UUID workOrderId, boolean purchaseOrder) {
        WorkOrder wo = workOrderRepository.findByTenantAndId(tenantId, workOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkOrder", workOrderId.toString()));
        if (purchaseOrder) {
            if (wo.getSupplier() == null || wo.getSupplier().isBlank()) {
                throw new za.co.handyflow.platform.shared.BusinessException(
                        "This work order has no supplier. A purchase order is for work done by an outside workshop.");
            }
            if (wo.getApprovedAt() == null) {
                throw new za.co.handyflow.platform.shared.BusinessException(
                        "Approve the work order before issuing a purchase order.");
            }
        }
        Vehicle v = vehicleRepository.findActiveById(tenantId, wo.getVehicleId()).orElse(null);

        Map<UUID, String> names = new HashMap<>();
        java.util.function.Function<UUID, String> techName = id -> id == null ? null : names.computeIfAbsent(id,
                k -> technicianRepository.findByTenantAndId(tenantId, k).map(Technician::getName).orElse(null));

        List<JobCardModel.Line> lines = wo.getLines().stream().map((WorkOrderLine l) -> new JobCardModel.Line(
                l.getLineType().name(), l.getDescription(), l.getPartNumber(), techName.apply(l.getTechnicianId()),
                l.getQuantity(), l.getUnitCost())).toList();

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);

        JobCardModel.Input in = new JobCardModel.Input(
                brand.companyName(), purchaseOrder ? purchaseOrderNumber(wo.getReferenceNumber()) : wo.getReferenceNumber(),
                wo.getReferenceNumber(), wo.getStatus().name(), wo.getPriority().name(), wo.getType().name(),
                wo.getCreatedAt() == null ? null : wo.getCreatedAt().atZone(SAST).toLocalDate(), wo.getScheduledFor(),
                v == null ? null : v.getRegistration(),
                v == null ? null : v.getMake() + " " + v.getModel(), v == null ? null : v.getVin(),
                wo.getOdometerIn(), v == null ? null : v.getEngineHours(),
                wo.getSupplier(), techName.apply(wo.getAssignedTechnicianId()), wo.getStartedAt(), wo.getCompletedAt(),
                wo.getQuotationRef(), wo.getTitle(), wo.getDescription(), wo.getCompletionNotes(),
                lines, wo.getQuotedAmount(), wo.getApprovedAt(), wo.getApprovalNote());

        JobCardModel doc = JobCardModel.of(in, ZonedDateTime.now(SAST));
        JobCardModel.Kind kind = purchaseOrder
                ? new JobCardModel.Kind(true, "PURCHASE ORDER", wo.getSupplier())
                : new JobCardModel.Kind(false, "WORKSHOP JOB CARD", "");
        return renderer.pdf("fleet-job-card", Map.of("doc", doc, "brand", brand, "kind", kind));
    }
}
