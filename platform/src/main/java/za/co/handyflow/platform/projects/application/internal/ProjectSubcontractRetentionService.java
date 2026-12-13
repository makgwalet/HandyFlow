package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.projects.SubcontractBilling;
import za.co.handyflow.platform.projects.domain.model.SubcontractClaim;
import za.co.handyflow.platform.projects.domain.model.SubcontractOrder;
import za.co.handyflow.platform.projects.domain.model.SubcontractPackage;
import za.co.handyflow.platform.projects.domain.model.SubcontractRetentionRelease;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.projects.dto.SubcontractDtos.OrderResponse;
import za.co.handyflow.platform.projects.dto.SubcontractRetentionDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Retention we hold back from a subcontractor. Held to date is the retention on the last certified or billed claim; a release pays part of it
 * through a draft AP bill and takes the same amount off the order's commitment. Tracked in Projects only: nothing is posted to Accounting.
 */
@Service
@RequiredArgsConstructor
public class ProjectSubcontractRetentionService {

    private final ProjectRepository projects;
    private final SubcontractOrderRepository orders;
    private final SubcontractPackageRepository packages;
    private final SubcontractClaimRepository claims;
    private final SubcontractRetentionReleaseRepository releases;
    private final ProjectSubcontractService orderService;
    private final ProjectCosting costing;

    @Autowired(required = false) private SubcontractBilling billing;

    @Transactional(readOnly = true)
    public RetentionView view(TenantId tenant, UUID projectId, UUID orderId) {
        requireProject(tenant, projectId);
        return viewOf(ownOrder(tenant, projectId, orderId));
    }

    @Transactional
    public RetentionView release(TenantId tenant, UUID projectId, UUID orderId, ReleaseRequest req, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownOrder(tenant, projectId, orderId);
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), orderId).orElseThrow();
        BigDecimal amount = req.amount() == null ? null : ClaimRules.money(req.amount());
        BigDecimal vat = req.vatAmount() == null ? null : ClaimRules.money(req.vatAmount());
        BigDecimal available = viewOf(o).available();
        String why = SubcontractClaimRules.releaseProblem(o.getStatus(), amount, available, vat, req.reason());
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CANNOT_RELEASE");
        if (billing == null) throw new HandyFlowException("Accounts payable is not available", HttpStatus.CONFLICT, "AP_UNAVAILABLE");
        if (o.getBudgetLineId() == null) throw new HandyFlowException("The order has no budget line", HttpStatus.CONFLICT, "NO_BUDGET_LINE");
        costing.requireCostAllowed(tenant, projectId, o.getBudgetLineId());
        LocalDate date = req.releaseDate() == null ? LocalDate.now() : req.releaseDate();
        SubcontractRetentionRelease r = releases.save(SubcontractRetentionRelease.create(tenant.getValue(), projectId, orderId,
                releases.maxNumber(orderId) + 1, amount, vat, date, req.reason().trim(), by, byName));
        String label = OrderResponse.label(o.getOrderNumber()) + "-R" + r.getReleaseNumber();
        SubcontractBilling.BillRef bill = billing.createDraftBill(tenant, o.getSupplierName(), r.getId().toString(), "SUB-" + label,
                "Subcontract retention release " + label + ": " + r.getReason(), date, date.plusDays(30), amount, vat, projectId, o.getBudgetLineId(), by);
        r.linkBill(bill.id(), bill.number());
        releases.save(r);
        releases.flush();
        String pkg = packages.findByTenantAndId(tenant.getValue(), o.getPackageId()).map(SubcontractPackage::getName).orElse(null);
        orderService.syncCommitment(tenant, o, pkg, by, byName);
        return viewOf(o);
    }

    private RetentionView viewOf(SubcontractOrder o) {
        SubcontractClaim last = null;
        for (SubcontractClaim c : claims.findByOrder(o.getId())) if ("CERTIFIED".equals(c.getStatus()) || "BILLED".equals(c.getStatus())) last = c;
        BigDecimal held = last == null ? BigDecimal.ZERO : last.getRetention();
        BigDecimal released = ClaimRules.money(releases.sumByOrder(o.getId()));
        BigDecimal available = ClaimRules.money(held.subtract(released).max(BigDecimal.ZERO));
        List<ReleaseView> list = releases.findByOrder(o.getId()).stream().map(r -> new ReleaseView(r.getId(), r.getReleaseNumber(), r.getAmount(),
                r.getVatAmount(), r.getReleaseDate(), r.getReason(), r.getBillNumber(), r.getCreatedByName())).toList();
        return new RetentionView(o.getId(), OrderResponse.label(o.getOrderNumber()), ClaimRules.money(held), released, available, list);
    }

    private void requireProject(TenantId tenant, UUID projectId) {
        projects.findByTenantAndId(tenant.getValue(), projectId).orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private SubcontractOrder ownOrder(TenantId tenant, UUID projectId, UUID id) {
        return orders.findByTenantAndId(tenant.getValue(), id).filter(o -> projectId.equals(o.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("Order not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }
}
