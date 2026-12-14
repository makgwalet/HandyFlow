package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.projects.SubcontractBilling;
import za.co.handyflow.platform.projects.SubcontractorDirectory;
import za.co.handyflow.platform.projects.SubcontractorDirectory.Compliance;
import za.co.handyflow.platform.projects.domain.model.*;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.projects.dto.SubcontractClaimDtos.*;
import za.co.handyflow.platform.projects.dto.SubcontractDtos.ComplianceView;
import za.co.handyflow.platform.projects.dto.SubcontractDtos.OrderResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Subcontractor claims. The subcontractor says how much of each order line is complete in total; the manager certifies a (usually lower)
 * cumulative amount; the certified claim becomes a draft AP bill for what is due after retention. The commitment on the order falls by
 * the amount billed (see {@link ProjectSubcontractService#syncCommitment}), so the cost is never counted twice. Retention is held back
 * from the bill and stays committed until it is released (a later pack).
 */
@Service
@RequiredArgsConstructor
public class ProjectSubcontractClaimService {

    private final ProjectRepository projects;
    private final ProjectActivityService activity;
    private final SubcontractOrderRepository orders;
    private final SubcontractOrderLineRepository orderLines;
    private final SubcontractPackageRepository packages;
    private final SubcontractClaimRepository claims;
    private final SubcontractClaimLineRepository claimLines;
    private final SubcontractContraChargeRepository contras;
    private final ProjectSubcontractService orderService;
    private final ProjectCosting costing;

    @Autowired(required = false) private SubcontractorDirectory directory;
    @Autowired(required = false) private SubcontractBilling billing;

    @Transactional(readOnly = true)
    public List<ClaimResponse> list(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        Map<UUID, SubcontractOrder> byId = new HashMap<>();
        orders.findByProject(tenant.getValue(), projectId).forEach(o -> byId.put(o.getId(), o));
        return claims.findByProject(tenant.getValue(), projectId).stream()
                .map(c -> view(c, byId.get(c.getOrderId()))).toList();
    }

    @Transactional(readOnly = true)
    public ClaimDetail detail(TenantId tenant, UUID projectId, UUID claimId) {
        requireProject(tenant, projectId);
        return detailOf(tenant, ownClaim(tenant, projectId, claimId));
    }

    @Transactional
    public ClaimDetail start(TenantId tenant, UUID projectId, StartRequest req, UUID by, String byName) {
        requireProject(tenant, projectId);
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), req.orderId())
                .filter(x -> projectId.equals(x.getProjectId())).orElseThrow(() -> notFound("Order not found"));
        List<SubcontractClaim> existing = claims.findByOrder(o.getId());
        boolean open = existing.stream().anyMatch(c -> "DRAFT".equals(c.getStatus()) || "CERTIFIED".equals(c.getStatus()));
        String why = SubcontractClaimRules.newClaimProblem(o.getStatus(), open);
        if (why != null) throw conflict(why, "CANNOT_START_CLAIM");
        SubcontractClaim c = claims.save(SubcontractClaim.create(tenant.getValue(), projectId, o.getId(), claims.maxNumber(o.getId()) + 1,
                req.periodEnd(), by, byName));
        Map<UUID, BigDecimal> prev = previousCertified(o.getId());
        for (SubcontractOrderLine l : orderLines.findByOrder(o.getId())) {
            BigDecimal p = prev.getOrDefault(l.getId(), BigDecimal.ZERO);
            claimLines.save(SubcontractClaimLine.create(tenant.getValue(), c.getId(), l.getId(), p, p));
        }
        recompute(c, o, c.getPeriodEnd(), null);
        claims.save(c);
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail update(TenantId tenant, UUID projectId, UUID claimId, UpdateRequest req) {
        requireProject(tenant, projectId);
        SubcontractClaim c = ownClaim(tenant, projectId, claimId);
        if (!"DRAFT".equals(c.getStatus())) throw conflict("Only a draft claim can be changed", "CLAIM_NOT_DRAFT");
        SubcontractOrder o = orders.findByTenantAndId(tenant.getValue(), c.getOrderId()).orElseThrow();
        Map<UUID, SubcontractOrderLine> ol = new HashMap<>();
        orderLines.findByOrder(o.getId()).forEach(l -> ol.put(l.getId(), l));
        Map<UUID, BigDecimal> prev = previousCertified(o.getId());
        Map<UUID, SubcontractClaimLine> mine = new HashMap<>();
        claimLines.findByClaim(c.getId()).forEach(l -> mine.put(l.getOrderLineId(), l));

        List<String> problems = new ArrayList<>();
        List<ClaimRules.LineInput> inputs = new ArrayList<>();
        for (LineRequest r : req.lines()) {
            SubcontractOrderLine line = ol.get(r.orderLineId());
            SubcontractClaimLine cl = mine.get(r.orderLineId());
            if (line == null || cl == null) throw bad("A line does not belong to this order", "LINE_NOT_ON_ORDER");
            String p = SubcontractClaimRules.claimedProblem(line.getLineNumber(), r.claimedCumulative(), line.getAmount());
            if (p != null) problems.add(p);
            BigDecimal previous = prev.getOrDefault(line.getId(), BigDecimal.ZERO);
            inputs.add(new ClaimRules.LineInput(line.getId(), line.getLineNumber(), line.getAmount(), previous, r.certifiedCumulative()));
            if (r.certifiedCumulative() != null && r.claimedCumulative() != null
                    && ClaimRules.money(r.certifiedCumulative()).compareTo(ClaimRules.money(r.claimedCumulative())) > 0)
                problems.add("Line " + line.getLineNumber() + ": certified is more than the subcontractor claimed");
        }
        problems.addAll(ClaimRules.lineProblems(inputs));
        if (!problems.isEmpty()) throw bad(String.join("; ", problems), "CLAIM_INVALID");
        for (LineRequest r : req.lines()) mine.get(r.orderLineId()).set(ClaimRules.money(r.claimedCumulative()), ClaimRules.money(r.certifiedCumulative()));
        claimLines.saveAll(mine.values());
        recompute(c, o, req.periodEnd(), req.notes());
        if (req.contraCharges() != null) {
            String contraWhy = SubcontractClaimRules.contraProblem(req.contraCharges().stream().map(ContraRequest::description).toList(),
                    req.contraCharges().stream().map(ContraRequest::amount).toList(), c.getDue());
            if (contraWhy != null) throw bad(contraWhy, "CONTRA_INVALID");
            contras.deleteByClaim(c.getId());
            contras.flush();
            BigDecimal total = BigDecimal.ZERO;
            for (ContraRequest r : req.contraCharges()) {
                BigDecimal a = ClaimRules.money(r.amount());
                contras.save(SubcontractContraCharge.create(tenant.getValue(), c.getId(), r.description().trim(), a));
                total = total.add(a);
            }
            c.setContra(ClaimRules.money(total));
        } else if (c.getContra().compareTo(c.getDue()) > 0) {
            throw bad("The contra-charges are more than the amount now due: change them too", "CONTRA_INVALID");
        }
        claims.save(c);
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail certify(TenantId tenant, UUID projectId, UUID claimId, String overrideReason, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownClaim(tenant, projectId, claimId);
        SubcontractClaim c = claims.findByTenantAndIdForUpdate(tenant.getValue(), claimId).orElseThrow();
        SubcontractOrder o = orders.findByTenantAndId(tenant.getValue(), c.getOrderId()).orElseThrow();
        Compliance comp = complianceOf(tenant, o);
        ClaimRules.Totals t = new ClaimRules.Totals(c.getGross(), c.getRetention(), c.getNet(), c.getDue());
        String why = SubcontractClaimRules.certifyProblem(c.getStatus(), t, comp.blocked(), overrideReason);
        if (why != null) throw conflict(why, "CANNOT_CERTIFY");
        if (!"ISSUED".equals(o.getStatus()) && !"COMPLETE".equals(o.getStatus())) throw conflict("The order is not issued", "ORDER_NOT_ISSUED");
        c.certify(comp.blocked() ? overrideReason : null, by, byName);
        claims.save(c);
        activity.note(tenant.getValue(), projectId, "SUBCONTRACT_CLAIM_CERTIFIED", "Claim " + OrderResponse.label(o.getOrderNumber()) + "-C" + c.getClaimNumber() + " certified" + (comp.blocked() ? " with a compliance override" : ""));
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail bill(TenantId tenant, UUID projectId, UUID claimId, BillRequest req, UUID by, String byName) {
        requireProject(tenant, projectId);
        ownClaim(tenant, projectId, claimId);
        SubcontractClaim c = claims.findByTenantAndIdForUpdate(tenant.getValue(), claimId).orElseThrow();
        SubcontractOrder o = orders.findByTenantAndIdForUpdate(tenant.getValue(), c.getOrderId()).orElseThrow();
        BigDecimal vat = req == null || req.vatAmount() == null ? null : ClaimRules.money(req.vatAmount());
        BigDecimal payable = SubcontractClaimRules.payable(c.getDue(), c.getContra());
        String why = SubcontractClaimRules.billProblem(c.getStatus(), payable, vat);
        if (why != null) throw conflict(why, "CANNOT_BILL");
        if (billing == null) throw conflict("Accounts payable is not available", "AP_UNAVAILABLE");
        if (o.getBudgetLineId() == null) throw conflict("The order has no budget line", "NO_BUDGET_LINE");
        costing.requireCostAllowed(tenant, projectId, o.getBudgetLineId());
        LocalDate billDate = req == null || req.billDate() == null ? LocalDate.now() : req.billDate();
        LocalDate dueDate = req == null || req.dueDate() == null ? billDate.plusDays(30) : req.dueDate();
        String label = OrderResponse.label(o.getOrderNumber()) + "-C" + c.getClaimNumber();
        SubcontractBilling.BillRef bill = billing.createDraftBill(tenant, o.getSupplierName(), c.getId().toString(), "SUB-" + label,
                "Subcontract claim " + label + " (retention " + c.getRetention().toPlainString() + " held back" + (c.getContra().signum() > 0 ? ", contra-charges " + c.getContra().toPlainString() : "") + ")", billDate, dueDate,
                payable, vat, projectId, o.getBudgetLineId(), by);
        c.markBilled(bill.id(), bill.number(), vat);
        claims.save(c);
        claims.flush();
        orderService.syncCommitment(tenant, o, packageName(o), by, byName);
        activity.note(tenant.getValue(), projectId, "SUBCONTRACT_CLAIM_BILLED", "Claim " + label + " billed as draft bill " + bill.number());
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail cancel(TenantId tenant, UUID projectId, UUID claimId) {
        requireProject(tenant, projectId);
        ownClaim(tenant, projectId, claimId);
        SubcontractClaim c = claims.findByTenantAndIdForUpdate(tenant.getValue(), claimId).orElseThrow();
        String why = SubcontractClaimRules.cancelProblem(c.getStatus());
        if (why != null) throw conflict(why, "CANNOT_CANCEL");
        c.cancel();
        claims.save(c);
        return detailOf(tenant, c);
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    /** Certified cumulative per order line as at the last claim that was not cancelled. */
    private Map<UUID, BigDecimal> previousCertified(UUID orderId) {
        SubcontractClaim last = lastCounted(orderId);
        Map<UUID, BigDecimal> m = new HashMap<>();
        if (last != null) claimLines.findByClaim(last.getId()).forEach(l -> m.put(l.getOrderLineId(), l.getCertifiedCumulative()));
        return m;
    }

    private SubcontractClaim lastCounted(UUID orderId) {
        SubcontractClaim last = null;
        for (SubcontractClaim c : claims.findByOrder(orderId)) if ("CERTIFIED".equals(c.getStatus()) || "BILLED".equals(c.getStatus())) last = c;
        return last;
    }

    /** Works the claim's figures out from its lines and stores them. The previous net is that of the last certified or billed claim. */
    private void recompute(SubcontractClaim c, SubcontractOrder o, LocalDate periodEnd, String notes) {
        Map<UUID, BigDecimal> prev = previousCertified(o.getId());
        Map<UUID, SubcontractOrderLine> ol = new HashMap<>();
        orderLines.findByOrder(o.getId()).forEach(l -> ol.put(l.getId(), l));
        List<ClaimRules.LineInput> inputs = new ArrayList<>();
        BigDecimal claimed = BigDecimal.ZERO;
        for (SubcontractClaimLine l : claimLines.findByClaim(c.getId())) {
            SubcontractOrderLine line = ol.get(l.getOrderLineId());
            inputs.add(new ClaimRules.LineInput(l.getOrderLineId(), line.getLineNumber(), line.getAmount(),
                    prev.getOrDefault(l.getOrderLineId(), BigDecimal.ZERO), l.getCertifiedCumulative()));
            claimed = claimed.add(l.getClaimedCumulative());
        }
        SubcontractClaim last = lastCounted(o.getId());
        BigDecimal prevNet = last == null ? BigDecimal.ZERO : last.getNet();
        ClaimRules.Totals t = ClaimRules.compute(inputs, o.getRetentionPct(), prevNet);
        c.setFigures(periodEnd, notes != null ? notes : c.getNotes(), ClaimRules.money(claimed), t.gross(), t.retention(), t.net(), t.due(), prevNet);
    }

    private ClaimDetail detailOf(TenantId tenant, SubcontractClaim c) {
        SubcontractOrder o = orders.findByTenantAndId(tenant.getValue(), c.getOrderId()).orElseThrow();
        Map<UUID, SubcontractClaimLine> mine = new HashMap<>();
        claimLines.findByClaim(c.getId()).forEach(l -> mine.put(l.getOrderLineId(), l));
        Map<UUID, BigDecimal> prev = previousCertifiedBefore(o.getId(), c.getClaimNumber());
        List<LineView> lines = new ArrayList<>();
        for (SubcontractOrderLine l : orderLines.findByOrder(o.getId())) {
            SubcontractClaimLine cl = mine.get(l.getId());
            if (cl == null) continue;
            lines.add(new LineView(l.getId(), l.getLineNumber(), l.getDescription(), l.getAmount(), prev.getOrDefault(l.getId(), BigDecimal.ZERO),
                    cl.getClaimedCumulative(), cl.getCertifiedCumulative()));
        }
        Compliance comp = complianceOf(tenant, o);
        List<ContraView> cv = contras.findByClaim(c.getId()).stream().map(x -> new ContraView(x.getId(), x.getDescription(), x.getAmount())).toList();
        return new ClaimDetail(view(c, o), lines, cv, new ComplianceView(comp.overall(), comp.problems(), comp.blocked()));
    }

    /** As shown: what was certified on the claim before this one. */
    private Map<UUID, BigDecimal> previousCertifiedBefore(UUID orderId, int claimNumber) {
        SubcontractClaim last = null;
        for (SubcontractClaim c : claims.findByOrder(orderId))
            if (c.getClaimNumber() < claimNumber && ("CERTIFIED".equals(c.getStatus()) || "BILLED".equals(c.getStatus()))) last = c;
        Map<UUID, BigDecimal> m = new HashMap<>();
        if (last != null) claimLines.findByClaim(last.getId()).forEach(l -> m.put(l.getOrderLineId(), l.getCertifiedCumulative()));
        return m;
    }

    private Compliance complianceOf(TenantId tenant, SubcontractOrder o) {
        return directory == null ? new Compliance("NOT_REQUIRED", List.of()) : directory.compliance(tenant, o.getSupplierId());
    }

    private String packageName(SubcontractOrder o) {
        return packages.findByTenantAndId(o.getTenantId(), o.getPackageId()).map(SubcontractPackage::getName).orElse(null);
    }

    private static ClaimResponse view(SubcontractClaim c, SubcontractOrder o) {
        return ClaimResponse.of(c, o == null ? "" : OrderResponse.label(o.getOrderNumber()), o == null ? "" : o.getSupplierName());
    }

    private void requireProject(TenantId tenant, UUID projectId) {
        projects.findByTenantAndId(tenant.getValue(), projectId).orElseThrow(() -> notFound("Project not found"));
    }

    private SubcontractClaim ownClaim(TenantId tenant, UUID projectId, UUID id) {
        return claims.findByTenantAndId(tenant.getValue(), id).filter(c -> projectId.equals(c.getProjectId())).orElseThrow(() -> notFound("Claim not found"));
    }

    private static HandyFlowException notFound(String m) { return new HandyFlowException(m, HttpStatus.NOT_FOUND, "NOT_FOUND"); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
    private static HandyFlowException conflict(String m, String code) { return new HandyFlowException(m, HttpStatus.CONFLICT, code); }
}
