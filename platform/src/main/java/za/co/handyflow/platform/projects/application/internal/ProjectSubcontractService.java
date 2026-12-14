package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.projects.SubcontractorDirectory;
import za.co.handyflow.platform.projects.SubcontractorDirectory.Compliance;
import za.co.handyflow.platform.projects.domain.model.*;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.projects.dto.SubcontractDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Subcontract packages and orders. An issued order commits its amount on the package's budget line; cancelling releases it.
 * The commitment is worked out from the order each time ({@link SubcontractRules#desiredCommitment}) and only the difference is
 * posted, with a numbered key, as purchase orders do. Supplier data comes through {@link SubcontractorDirectory}.
 */
@Service
@RequiredArgsConstructor
public class ProjectSubcontractService {

    private final ProjectRepository projects;
    private final ProjectActivityService activity;
    private final ProjectBudgetLineRepository budgetLines;
    private final SubcontractPackageRepository packages;
    private final SubcontractOrderRepository orders;
    private final SubcontractOrderLineRepository orderLines;
    private final ProjectCosting costing;
    private final SubcontractClaimRepository claims;
    private final SubcontractRetentionReleaseRepository releases;

    @Autowired(required = false)
    private SubcontractorDirectory directory;

    // ── Packages ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PackageResponse> packages(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        Map<UUID, BigDecimal> ordered = new HashMap<>();
        for (SubcontractOrder o : orders.findByProject(tenant.getValue(), projectId))
            if (!"CANCELLED".equals(o.getStatus())) ordered.merge(o.getPackageId(), o.getAmount(), BigDecimal::add);
        return packages.findByProject(tenant.getValue(), projectId).stream()
                .map(p -> PackageResponse.of(p, SubcontractRules.money(ordered.getOrDefault(p.getId(), BigDecimal.ZERO)))).toList();
    }

    @Transactional
    public PackageResponse createPackage(TenantId tenant, UUID projectId, PackageRequest req) {
        requireProject(tenant, projectId);
        requireBudgetLine(tenant, projectId, req.budgetLineId());
        BigDecimal budget = nonNegative(req.budgetAmount());
        SubcontractPackage p = packages.save(SubcontractPackage.create(tenant.getValue(), projectId, packages.maxNumber(projectId) + 1,
                req.name().trim(), req.scope(), req.budgetLineId(), budget));
        return PackageResponse.of(p, BigDecimal.ZERO);
    }

    @Transactional
    public PackageResponse updatePackage(TenantId tenant, UUID projectId, UUID packageId, PackageRequest req) {
        requireProject(tenant, projectId);
        SubcontractPackage p = ownPackage(tenant, projectId, packageId);
        requireBudgetLine(tenant, projectId, req.budgetLineId());
        try { p.change(req.name().trim(), req.scope(), req.budgetLineId(), nonNegative(req.budgetAmount())); }
        catch (IllegalStateException e) { throw conflict(e.getMessage(), "PACKAGE_CLOSED"); }
        packages.save(p);
        return packages(tenant, projectId).stream().filter(r -> r.id().equals(packageId)).findFirst().orElseThrow();
    }

    @Transactional
    public PackageResponse closePackage(TenantId tenant, UUID projectId, UUID packageId) {
        requireProject(tenant, projectId);
        SubcontractPackage p = ownPackage(tenant, projectId, packageId);
        boolean draft = orders.findByProject(tenant.getValue(), projectId).stream()
                .anyMatch(o -> o.getPackageId().equals(packageId) && "DRAFT".equals(o.getStatus()));
        if (draft) throw conflict("A draft order is still open on this package: issue or cancel it first", "DRAFT_ORDER_OPEN");
        p.close();
        packages.save(p);
        return packages(tenant, projectId).stream().filter(r -> r.id().equals(packageId)).findFirst().orElseThrow();
    }

    // ── Orders ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<OrderResponse> orders(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        Map<UUID, String> names = packageNames(tenant, projectId);
        return orders.findByProject(tenant.getValue(), projectId).stream().map(o -> OrderResponse.of(o, names.get(o.getPackageId()))).toList();
    }

    @Transactional(readOnly = true)
    public OrderDetail detail(TenantId tenant, UUID projectId, UUID orderId) {
        requireProject(tenant, projectId);
        return detailOf(tenant, ownOrder(tenant, projectId, orderId));
    }

    @Transactional
    public OrderDetail create(TenantId tenant, UUID projectId, OrderRequest req, UUID by, String byName) {
        requireProject(tenant, projectId);
        SubcontractPackage pkg = ownPackage(tenant, projectId, req.packageId());
        if ("CLOSED".equals(pkg.getStatus())) throw conflict("This package is closed", "PACKAGE_CLOSED");
        SubcontractorDirectory.Supplier sup = requireSupplier(tenant, req.supplierId());
        checkRetention(req.retentionPct());
        SubcontractOrder o = orders.save(SubcontractOrder.create(tenant.getValue(), projectId, pkg.getId(), orders.maxNumber(projectId) + 1,
                sup.id(), sup.name(), pkg.getBudgetLineId(), req.retentionPct(), req.startDate(), req.endDate(), by, byName));
        o.setAmount(replaceLines(tenant, o, req.lines()));
        orders.save(o);
        return detailOf(tenant, o);
    }

    @Transactional
    public OrderDetail update(TenantId tenant, UUID projectId, UUID orderId, OrderRequest req) {
        requireProject(tenant, projectId);
        SubcontractOrder o = ownOrder(tenant, projectId, orderId);
        if (!SubcontractRules.editable(o.getStatus())) throw conflict("Only a draft order can be changed", "ORDER_NOT_DRAFT");
        SubcontractPackage pkg = ownPackage(tenant, projectId, req.packageId());
        if ("CLOSED".equals(pkg.getStatus())) throw conflict("This package is closed", "PACKAGE_CLOSED");
        SubcontractorDirectory.Supplier sup = requireSupplier(tenant, req.supplierId());
        checkRetention(req.retentionPct());
        BigDecimal amount = replaceLines(tenant, o, req.lines());
        o.edit(sup.id(), sup.name(), pkg.getBudgetLineId(), req.retentionPct(), req.startDate(), req.endDate(), amount);
        orders.save(o);
        return detailOf(tenant, o);
    }

    @Transactional
    public OrderDetail issue(TenantId tenant, UUID projectId, UUID orderId, String overrideReason, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownOrder(tenant, projectId, orderId);
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), orderId).orElseThrow();
        SubcontractPackage pkg = ownPackage(tenant, projectId, o.getPackageId());
        SubcontractorDirectory.Supplier sup = directory == null ? null : directory.find(tenant, o.getSupplierId()).orElse(null);
        Compliance comp = sup == null ? new Compliance("NOT_REQUIRED", List.of()) : directory.compliance(tenant, o.getSupplierId());
        int lineCount = orderLines.findByOrder(orderId).size();
        String why = SubcontractRules.issueProblem(o.getStatus(), lineCount, o.getAmount(), pkg.getBudgetLineId() != null,
                sup != null && sup.active(), comp.blocked(), overrideReason);
        if (why != null) throw conflict(why, "CANNOT_ISSUE");
        costing.requireCostAllowed(tenant, projectId, pkg.getBudgetLineId());
        o.edit(o.getSupplierId(), o.getSupplierName(), pkg.getBudgetLineId(), o.getRetentionPct(), o.getStartDate(), o.getEndDate(), o.getAmount());
        o.issue(comp.blocked() ? overrideReason : null, by, byName);
        pkg.markAwarded();
        packages.save(pkg);
        orders.save(o);
        syncCommitment(tenant, o, pkg.getName(), by, byName);
        activity.note(tenant.getValue(), projectId, "SUBCONTRACT_ISSUED", OrderResponse.label(o.getOrderNumber()) + " issued to " + o.getSupplierName());
        return detailOf(tenant, o);
    }

    @Transactional
    public OrderDetail cancel(TenantId tenant, UUID projectId, UUID orderId, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownOrder(tenant, projectId, orderId);
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), orderId).orElseThrow();
        if (claims.sumBilledDue(orderId).signum() > 0) throw conflict("Claims have been billed on this order, so it cannot be cancelled", "CLAIMS_BILLED");
        String why = SubcontractRules.cancelProblem(o.getStatus());
        if (why != null) throw conflict(why, "CANNOT_CANCEL");
        o.cancel();
        orders.save(o);
        syncCommitment(tenant, o, packageNames(tenant, projectId).get(o.getPackageId()), by, byName);
        activity.note(tenant.getValue(), projectId, "SUBCONTRACT_CANCELLED", OrderResponse.label(o.getOrderNumber()) + " cancelled");
        return detailOf(tenant, o);
    }

    @Transactional(readOnly = true)
    public List<SupplierView> suppliers(TenantId tenant, UUID projectId, String query) {
        requireProject(tenant, projectId);
        if (directory == null) return List.of();
        return directory.activeSuppliers(tenant, query).stream().map(s -> new SupplierView(s.id(), s.name())).toList();
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    /** Posts only the difference (the amount, less what claims billed so far, which AP cost now carries) between what the order has committed on the project and what it should. */
    void syncCommitment(TenantId tenant, SubcontractOrder o, String packageName, UUID by, String byName) {
        if (o.getBudgetLineId() == null) return;
        BigDecimal desired = SubcontractRules.desiredCommitment(o.getStatus(), o.getAmount(), claims.sumBilledDue(o.getId()).add(releases.sumByOrder(o.getId())), retentionAvailable(o));
        BigDecimal delta = SubcontractRules.delta(o.getCommitted(), desired);
        if (delta.signum() == 0) return;
        int seq = o.recordCommitment(desired);
        orders.save(o);
        costing.commit(tenant, o.getProjectId(), o.getBudgetLineId(), delta, "SUBCONTRACT", OrderResponse.label(o.getOrderNumber()),
                o.getSupplierName() + (packageName == null ? "" : " — " + packageName), LocalDate.now(),
                "SUBCONTRACT:" + o.getId() + ":commit:" + seq, by, byName);
    }

    /** Retention held on the last certified or billed claim, less what has been released. */
    private BigDecimal retentionAvailable(SubcontractOrder o) {
        BigDecimal held = BigDecimal.ZERO;
        for (SubcontractClaim c : claims.findByOrder(o.getId())) if ("CERTIFIED".equals(c.getStatus()) || "BILLED".equals(c.getStatus())) held = c.getRetention();
        return held.subtract(releases.sumByOrder(o.getId())).max(BigDecimal.ZERO);
    }

    @Transactional
    public OrderDetail complete(TenantId tenant, UUID projectId, UUID orderId, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownOrder(tenant, projectId, orderId);
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), orderId).orElseThrow();
        boolean open = claims.findByOrder(orderId).stream().anyMatch(c -> "DRAFT".equals(c.getStatus()) || "CERTIFIED".equals(c.getStatus()));
        String why = SubcontractRules.completeProblem(o.getStatus(), open);
        if (why != null) throw conflict(why, "CANNOT_COMPLETE");
        o.complete();
        orders.save(o);
        syncCommitment(tenant, o, packageNames(tenant, projectId).get(o.getPackageId()), by, byName);
        activity.note(tenant.getValue(), projectId, "SUBCONTRACT_COMPLETED", OrderResponse.label(o.getOrderNumber()) + " marked complete");
        return detailOf(tenant, o);
    }

    /** Replaces the order's lines and returns their total. */
    private BigDecimal replaceLines(TenantId tenant, SubcontractOrder o, List<OrderLineRequest> lines) {
        if (lines == null || lines.isEmpty()) throw bad("Add at least one line", "NO_LINES");
        orderLines.deleteByOrder(o.getId());
        orderLines.flush();
        List<BigDecimal> amounts = new ArrayList<>();
        int n = 0;
        for (OrderLineRequest l : lines) {
            if (l.amount() == null || l.amount().signum() < 0) throw bad("A line amount cannot be below zero", "AMOUNT_INVALID");
            BigDecimal a = SubcontractRules.money(l.amount());
            orderLines.save(SubcontractOrderLine.create(tenant.getValue(), o.getId(), ++n, l.description().trim(), a));
            amounts.add(a);
        }
        return SubcontractRules.total(amounts);
    }

    private OrderDetail detailOf(TenantId tenant, SubcontractOrder o) {
        Compliance c = directory == null ? new Compliance("NOT_REQUIRED", List.of()) : directory.compliance(tenant, o.getSupplierId());
        return new OrderDetail(OrderResponse.of(o, packageNames(tenant, o.getProjectId()).get(o.getPackageId())),
                orderLines.findByOrder(o.getId()).stream().map(LineResponse::of).toList(),
                new ComplianceView(c.overall(), c.problems(), c.blocked()));
    }

    private Map<UUID, String> packageNames(TenantId tenant, UUID projectId) {
        Map<UUID, String> m = new HashMap<>();
        packages.findByProject(tenant.getValue(), projectId).forEach(p -> m.put(p.getId(), p.getName()));
        return m;
    }

    private SubcontractorDirectory.Supplier requireSupplier(TenantId tenant, UUID supplierId) {
        if (directory == null) throw conflict("Suppliers are not available", "SUPPLIERS_UNAVAILABLE");
        SubcontractorDirectory.Supplier s = directory.find(tenant, supplierId)
                .orElseThrow(() -> new HandyFlowException("Supplier not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (!s.active()) throw conflict("The supplier is not active", "SUPPLIER_INACTIVE");
        return s;
    }

    private void requireBudgetLine(TenantId tenant, UUID projectId, UUID budgetLineId) {
        if (budgetLineId == null) return;
        budgetLines.findByTenantAndId(tenant.getValue(), budgetLineId).filter(b -> projectId.equals(b.getProjectId()))
                .orElseThrow(() -> bad("That budget line is not on this project", "BUDGET_LINE_NOT_ON_PROJECT"));
    }

    private static void checkRetention(BigDecimal pct) {
        String p = SubcontractRules.retentionProblem(pct);
        if (p != null) throw bad(p, "RETENTION_INVALID");
    }

    private static BigDecimal nonNegative(BigDecimal a) {
        if (a == null) return BigDecimal.ZERO;
        if (a.signum() < 0) throw bad("The amount cannot be below zero", "AMOUNT_INVALID");
        return SubcontractRules.money(a);
    }

    private void requireProject(TenantId tenant, UUID projectId) {
        projects.findByTenantAndId(tenant.getValue(), projectId)
                .orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private SubcontractPackage ownPackage(TenantId tenant, UUID projectId, UUID id) {
        return packages.findByTenantAndId(tenant.getValue(), id).filter(p -> projectId.equals(p.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("Package not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private SubcontractOrder ownOrder(TenantId tenant, UUID projectId, UUID id) {
        return orders.findByTenantAndId(tenant.getValue(), id).filter(o -> projectId.equals(o.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("Order not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
    private static HandyFlowException conflict(String m, String code) { return new HandyFlowException(m, HttpStatus.CONFLICT, code); }
}
