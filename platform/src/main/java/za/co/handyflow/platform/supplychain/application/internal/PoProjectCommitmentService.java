package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.domain.enums.InvoiceStatus;
import za.co.handyflow.platform.supplychain.domain.model.ScPurchaseOrder;
import za.co.handyflow.platform.supplychain.domain.repository.ScPurchaseOrderRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScSupplierInvoiceRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Keeps a purchase order's commitment on its project in step with the order. {@link #sync} works out what the order should
 * have committed now and posts only the difference, so approval, amendments and invoicing all call the same thing and the
 * project never double counts. Each adjustment has its own key, so a retry posts nothing twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PoProjectCommitmentService {

    private final ScPurchaseOrderRepository poRepo;
    private final ScSupplierInvoiceRepository invoiceRepo;

    @Autowired(required = false)
    private ProjectCosting projectCosting;

    /** Checks the choice (both or neither) and stores it on a draft order. */
    public void assign(TenantId tenantId, ScPurchaseOrder po, UUID projectId, UUID budgetLineId) {
        if (projectId == null && budgetLineId == null && po.getProjectId() == null) return;
        if (projectId != null || budgetLineId != null) requireProjects().requireCostAllowed(tenantId, projectId, budgetLineId);
        po.assignProject(projectId, budgetLineId);
    }

    /** Refuses when the project can no longer take cost; used when the order is approved. */
    public void requireStillAllowed(TenantId tenantId, ScPurchaseOrder po) {
        if (po.getProjectId() == null) return;
        requireProjects().requireCostAllowed(tenantId, po.getProjectId(), po.getProjectBudgetLineId());
    }

    /** Posts the difference between what the order has committed and what it should. Does nothing for an order with no project. */
    public void sync(TenantId tenantId, ScPurchaseOrder po) {
        if (po.getProjectId() == null || po.getProjectBudgetLineId() == null || projectCosting == null) return;
        BigDecimal invoiced = invoiceRepo.sumHandedOffSubtotalForPo(tenantId.getValue(), po.getId(), InvoiceStatus.CANCELLED);
        BigDecimal desired = PoCommitmentRules.desired(po.getStatus(), po.getSubtotal(), invoiced, po.getExchangeRate());
        BigDecimal delta = PoCommitmentRules.delta(po.getProjectCommitted(), desired);
        if (delta.signum() == 0) return;
        int seq = po.recordProjectCommitment(desired);
        projectCosting.commit(tenantId, po.getProjectId(), po.getProjectBudgetLineId(), delta, "PURCHASE_ORDER", po.getOrderNumber(),
                po.getSupplierName() + " — " + po.getOrderNumber(), LocalDate.now(),
                "PO:" + po.getId() + ":commit:" + seq, null, "Procurement");
        poRepo.save(po);
        log.info("[SCM] PO {} commitment on project now {} (change {})", po.getOrderNumber(), desired, delta);
    }

    private ProjectCosting requireProjects() {
        if (projectCosting == null) throw new HandyFlowException("Projects is not available", HttpStatus.CONFLICT, "PROJECTS_UNAVAILABLE");
        return projectCosting;
    }
}
