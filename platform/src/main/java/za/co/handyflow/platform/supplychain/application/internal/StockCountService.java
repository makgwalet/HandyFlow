package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;
import za.co.handyflow.platform.supplychain.domain.model.ScCountPolicy;
import za.co.handyflow.platform.supplychain.domain.model.ScInventory;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCount;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCountLine;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;
import za.co.handyflow.platform.supplychain.domain.repository.*;
import za.co.handyflow.platform.supplychain.dto.StockCountDtos.*;

import java.math.BigDecimal;
import java.util.*;

/**
 * SC3: create, count, submit, approve, reject and apply a stock count. Every decision is made by {@link StockCountRules}; this class loads the
 * data, saves the result, writes the stock movement and the audit trail. Nothing here is reachable until SC4 adds routes, and nothing existing calls it.
 * An adjustment adds the variance to what is on hand now. A rejected line never changes stock. A count cannot be approved by the person who counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockCountService {

    static final String REF_TYPE = "STOCK_COUNT";

    private final ScStockCountRepository counts;
    private final ScStockCountLineRepository lines;
    private final ScCountPolicyRepository policies;
    private final ScInventoryRepository inventory;
    private final ScStockLocationRepository locations;
    private final ScStockMovementRepository movements;
    private final TenantSequenceService sequences;
    private final AuditTrailFacade trail;

    // ── Settings ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PolicyView policy(TenantId tenantId) {
        return policies.findById(tenantId.getValue()).map(p -> new PolicyView(p.getVarianceThreshold(), p.getRepeatCounts()))
                .orElse(new PolicyView(StockCountRules.DEFAULT_THRESHOLD, StockCountRules.DEFAULT_REPEAT_COUNTS));
    }

    @Transactional
    public PolicyView updatePolicy(TenantId tenantId, UUID userId, String userName, UpdatePolicy req) {
        if (req.varianceThreshold() != null) {
            String problem = StockCountRules.thresholdProblem(req.varianceThreshold());
            if (problem != null) throw bad(problem);
        }
        if (req.repeatCounts() != null && req.repeatCounts() < 1) throw bad("Repeated variance needs at least 1 count");
        var before = policy(tenantId);
        ScCountPolicy p = policies.findById(tenantId.getValue()).orElseGet(() -> ScCountPolicy.create(tenantId.getValue()));
        p.update(req.varianceThreshold(), req.repeatCounts(), userId, userName);
        policies.save(p);
        trail.record(tenantId, "SCM_COUNT_POLICY_CHANGED", "COUNT_POLICY", tenantId.getValue(),
                Map.of("varianceThreshold", before.varianceThreshold(), "repeatCounts", before.repeatCounts()),
                Map.of("varianceThreshold", p.getVarianceThreshold(), "repeatCounts", p.getRepeatCounts()));
        return new PolicyView(p.getVarianceThreshold(), p.getRepeatCounts());
    }

    // ── Create ────────────────────────────────────────────────────────────────

    /** Opens a count with a snapshot of expected quantity and average cost for each item. A count is of one location. */
    @Transactional
    public CountView create(TenantId tenantId, UUID userId, String userName, CreateCount req) {
        UUID tid = tenantId.getValue();
        if (req.locationId() == null) throw bad("Choose the location to count");
        locations.findActiveByTenantIdAndId(tid, req.locationId()).orElseThrow(() -> new HandyFlowException("Location not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        List<ScInventory> rows = inventory.findByTenantIdAndLocation(tid, req.locationId());
        if (req.catalogueItemIds() != null && !req.catalogueItemIds().isEmpty()) {
            Set<UUID> wanted = new HashSet<>(req.catalogueItemIds());
            rows = rows.stream().filter(r -> wanted.contains(r.getCatalogueItemId())).toList();
            if (rows.size() != wanted.size()) throw bad("Some of the chosen items have no stock record at this location");
        }
        if (rows.isEmpty()) throw bad("There is nothing to count at this location");
        String number = "CNT-" + String.format("%06d", sequences.nextValue(tenantId, "CNT"));
        ScStockCount c = counts.save(ScStockCount.open(tid, number, req.locationId(), req.blind(), req.notes(), userId, userName));
        for (ScInventory i : rows) {
            lines.save(ScStockCountLine.open(tid, c.getId(), i.getId(), i.getCatalogueItemId(), i.getQtyOnHand(), i.getAvgCost()));
        }
        trail.record(tenantId, "SCM_COUNT_OPENED", "STOCK_COUNT", c.getId(), null,
                Map.of("number", number, "location", req.locationId().toString(), "blind", req.blind(), "lines", rows.size()));
        return view(c, lines.findForCount(c.getId(), tid), false);
    }

    // ── Count ─────────────────────────────────────────────────────────────────

    /** Records counted quantities on a draft count. The decision for each line is worked out now and again at submit. */
    @Transactional
    public CountView recordCounts(TenantId tenantId, UUID userId, UUID countId, RecordCounts req) {
        UUID tid = tenantId.getValue();
        ScStockCount c = counts.lockByIdAndTenantId(countId, tid).orElseThrow(() -> notFound("Count"));
        if (!c.isDraft()) throw bad("Only a draft count can be changed");
        if (req.entries() == null || req.entries().isEmpty()) throw bad("Nothing to record");
        Map<UUID, ScStockCountLine> byId = new HashMap<>();
        for (ScStockCountLine l : lines.findForCount(countId, tid)) byId.put(l.getId(), l);
        var policy = policy(tenantId);
        for (CountEntry e : req.entries()) {
            ScStockCountLine l = byId.get(e.lineId());
            if (l == null) throw bad("A line does not belong to this count");
            if (e.countedQty() == null) throw bad("Enter a counted quantity for every line you record");
            BigDecimal variance;
            try { variance = StockCountRules.variance(e.countedQty(), l.getExpectedQty()); } catch (IllegalArgumentException ex) { throw bad(ex.getMessage()); }
            // A blind counter must not learn which items differ, and "give a reason" would tell them. So on a blind count a missing reason is
            // recorded as OTHER (no specific reason given) instead of being asked for.
            String reason = e.reasonCode();
            if (c.isBlind() && variance.signum() != 0 && (reason == null || reason.isBlank())) reason = StockCountRules.OTHER;
            String reasonProblem = StockCountRules.reasonProblem(variance, reason);
            if (reasonProblem != null) throw bad(reasonProblem);
            ScInventory inv = inventory.findByTenantIdAndId(tid, l.getInventoryId()).orElseThrow(() -> notFound("Stock record"));
            var d = decide(l.getUnitCost(), variance, reason, inv.isControlled(), tid, l, countId, policy);
            l.record(e.countedQty(), variance, StockCountRules.amount(variance, l.getUnitCost()), variance.signum() == 0 ? null : reason,
                    d.lineStatus(), String.join(",", d.reasons()), userId);
            lines.save(l);
        }
        return view(c, lines.findForCount(countId, tid), false);
    }

    private StockCountRules.Decision decide(BigDecimal unitCost, BigDecimal variance, String reason, boolean controlled, UUID tid,
                                            ScStockCountLine line, UUID countId, PolicyView policy) {
        BigDecimal amount = StockCountRules.amount(variance, unitCost);
        // "Repeated" needs at least two counts; a setting of 1 switches the rule off rather than sending every variance to a manager.
        boolean repeated = false;
        if (variance.signum() != 0 && policy.repeatCounts() >= 2) {
            List<Boolean> earlier = lines.earlierVariances(tid, line.getInventoryId(), countId, PageRequest.of(0, policy.repeatCounts() - 1));
            repeated = StockCountRules.repeated(true, earlier, policy.repeatCounts());
        }
        return StockCountRules.decide(variance, amount, policy.varianceThreshold(), reason, controlled, repeated);
    }

    // ── Submit ────────────────────────────────────────────────────────────────

    /**
     * Submits a draft count. Every line must be counted. Lines are decided again with today's settings. A line that needs no manager is applied
     * now; lines that need one wait. If any applied line can no longer be applied (stock moved), the whole submit is refused and nothing changes.
     */
    @Transactional
    public CountView submit(TenantId tenantId, UUID userId, String userName, UUID countId) {
        UUID tid = tenantId.getValue();
        ScStockCount c = counts.lockByIdAndTenantId(countId, tid).orElseThrow(() -> notFound("Count"));
        if (!c.isDraft()) throw bad("Only a draft count can be submitted");
        List<ScStockCountLine> all = lines.findForCount(countId, tid);
        long missing = all.stream().filter(l -> l.getCountedQty() == null).count();
        if (missing > 0) throw bad(missing + " item(s) have not been counted yet. Count them, or open a new count without them.");
        var policy = policy(tenantId);
        List<StockCountRules.Decision> decisions = new ArrayList<>();
        for (ScStockCountLine l : all) {
            ScInventory inv = inventory.findByTenantIdAndId(tid, l.getInventoryId()).orElseThrow(() -> notFound("Stock record"));
            var d = decide(l.getUnitCost(), l.getVarianceQty(), l.getReasonCode(), inv.isControlled(), tid, l, countId, policy);
            l.redecide(d.lineStatus(), String.join(",", d.reasons()));
            decisions.add(d);
        }
        c.submit(StockCountRules.statusAfterSubmit(decisions), userId);
        counts.save(c);
        for (ScStockCountLine l : all) {
            if (StockCountRules.AUTO_ACCEPTED.equals(l.getStatus())) apply(tenantId, userId, userName, c, l);
            lines.save(l);
        }
        trail.record(tenantId, "SCM_COUNT_SUBMITTED", "STOCK_COUNT", c.getId(), null,
                Map.of("number", c.getCountNumber(), "status", c.getStatus(), "waitingForReview", decisions.stream().filter(StockCountRules.Decision::needsReview).count()));
        return view(c, all, false);
    }

    // ── Review ────────────────────────────────────────────────────────────────

    @Transactional
    public CountView approve(TenantId tenantId, UUID userId, String userName, UUID lineId, String note) {
        UUID tid = tenantId.getValue();
        ScStockCountLine l = lines.lockByIdAndTenantId(lineId, tid).orElseThrow(() -> notFound("Count line"));
        ScStockCount c = counts.lockByIdAndTenantId(l.getCountId(), tid).orElseThrow(() -> notFound("Count"));
        String problem = StockCountRules.reviewerProblem(userId, l.getCountedBy(), true);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SAME_PERSON");
        if (!StockCountRules.NEEDS_REVIEW.equals(l.getStatus())) throw bad("This line is not waiting for review");
        l.approve(userId, userName, note);
        apply(tenantId, userId, userName, c, l);
        lines.save(l);
        trail.record(tenantId, "SCM_COUNT_VARIANCE_APPROVED", "STOCK_COUNT", c.getId(), null, reviewFacts(c, l));
        return afterReview(c, tid);
    }

    /** Sends a variance back for investigation. Stock is not changed. */
    @Transactional
    public CountView reject(TenantId tenantId, UUID userId, String userName, UUID lineId, String note) {
        UUID tid = tenantId.getValue();
        ScStockCountLine l = lines.lockByIdAndTenantId(lineId, tid).orElseThrow(() -> notFound("Count line"));
        ScStockCount c = counts.lockByIdAndTenantId(l.getCountId(), tid).orElseThrow(() -> notFound("Count"));
        String problem = StockCountRules.reviewerProblem(userId, l.getCountedBy(), true);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SAME_PERSON");
        String noteProblem = StockCountRules.rejectionProblem(note);
        if (noteProblem != null) throw bad(noteProblem);
        if (!StockCountRules.NEEDS_REVIEW.equals(l.getStatus())) throw bad("This line is not waiting for review");
        l.reject(userId, userName, note);
        lines.save(l);
        trail.record(tenantId, "SCM_COUNT_VARIANCE_REJECTED", "STOCK_COUNT", c.getId(), null, reviewFacts(c, l));
        return afterReview(c, tid);
    }

    @Transactional
    public CountView cancel(TenantId tenantId, UUID countId) {
        UUID tid = tenantId.getValue();
        ScStockCount c = counts.lockByIdAndTenantId(countId, tid).orElseThrow(() -> notFound("Count"));
        if (!c.isDraft()) throw bad("Only a draft count can be cancelled");
        c.cancel();
        counts.save(c);
        trail.record(tenantId, "SCM_COUNT_CANCELLED", "STOCK_COUNT", c.getId(), null, Map.of("number", c.getCountNumber()));
        return view(c, lines.findForCount(countId, tid), false);
    }

    private CountView afterReview(ScStockCount c, UUID tid) {
        List<ScStockCountLine> all = lines.findForCount(c.getId(), tid);
        if (StockCountRules.CLOSED.equals(StockCountRules.statusAfterReview(all.stream().map(ScStockCountLine::getStatus).toList()))) {
            c.closeAfterReview();
            counts.save(c);
        }
        return view(c, all, true);
    }

    // ── Apply ─────────────────────────────────────────────────────────────────

    /** Writes the adjustment: the variance added to what is on hand now, under the stock record's lock, once. */
    private void apply(TenantId tenantId, UUID userId, String userName, ScStockCount c, ScStockCountLine l) {
        BigDecimal variance = l.getVarianceQty();
        if (variance == null || variance.signum() == 0) return;
        ScInventory inv = inventory.lockByTenantIdAndId(tenantId.getValue(), l.getInventoryId()).orElseThrow(() -> notFound("Stock record"));
        String problem = StockCountRules.applyProblem(inv.getQtyOnHand(), variance, l.getMovementId() != null);
        if (problem != null) throw bad(problem + " (" + c.getCountNumber() + ")");
        BigDecimal before = inv.getQtyOnHand();
        String type = variance.signum() > 0 ? "ADJUSTMENT_UP" : "ADJUSTMENT_DOWN";
        ScStockMovement mv = ScStockMovement.record(tenantId.getValue(), inv, type, variance, l.getUnitCost(), REF_TYPE, c.getId(), c.getCountNumber(), userId, userName);
        inv.adjustQty(variance, null);   // no cost given: a count never changes the average cost
        inventory.save(inv);
        movements.save(mv);
        l.applied(mv.getId());
        trail.record(tenantId, "SCM_COUNT_ADJUSTMENT_APPLIED", "STOCK_COUNT", c.getId(), Map.of("qtyOnHand", before),
                Map.of("qtyOnHand", inv.getQtyOnHand(), "variance", variance, "line", l.getId().toString()));
    }

    private static Map<String, Object> reviewFacts(ScStockCount c, ScStockCountLine l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("number", c.getCountNumber()); m.put("line", l.getId().toString());
        m.put("expected", l.getExpectedQty()); m.put("counted", l.getCountedQty()); m.put("variance", l.getVarianceQty());
        m.put("amount", l.getVarianceAmount()); m.put("reason", l.getReasonCode()); m.put("why", l.getReviewReasons());
        m.put("status", l.getStatus()); m.put("note", l.getReviewNote());
        return m;
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /** A count, with the expected quantity and variance left out when it is a blind draft and the reader is not a reviewer. */
    @Transactional(readOnly = true)
    public CountView get(TenantId tenantId, UUID countId, boolean reviewer) {
        ScStockCount c = counts.findByIdAndTenantId(countId, tenantId.getValue()).orElseThrow(() -> notFound("Count"));
        return view(c, lines.findForCount(countId, tenantId.getValue()), reviewer);
    }

    @Transactional(readOnly = true)
    public List<CountSummary> recent(TenantId tenantId) {
        return counts.findRecent(tenantId.getValue(), PageRequest.of(0, 100)).stream().map(StockCountService::summary).toList();
    }

    /** Lines waiting for a manager, oldest first. */
    @Transactional(readOnly = true)
    public List<LineView> waitingForReview(TenantId tenantId) {
        return lines.findNeedingReview(tenantId.getValue()).stream().map(l -> lineView(l, true)).toList();
    }

    /** Rejected lines whose item has not been counted again since. */
    @Transactional(readOnly = true)
    public List<LineView> toInvestigate(TenantId tenantId) {
        return lines.findToInvestigate(tenantId.getValue()).stream().map(l -> lineView(l, true)).toList();
    }

    static CountSummary summary(ScStockCount c) {
        return new CountSummary(c.getId(), c.getCountNumber(), c.getLocationId(), c.getStatus(), c.isBlind(), c.getCreatedAt(), c.getSubmittedAt());
    }

    static CountView view(ScStockCount c, List<ScStockCountLine> ls, boolean reviewer) {
        boolean show = StockCountRules.showsExpected(c.isBlind(), c.getStatus(), reviewer);
        return new CountView(c.getId(), c.getCountNumber(), c.getLocationId(), c.getStatus(), c.isBlind(), c.getNotes(), c.getCreatedByName(),
                c.getCreatedAt(), c.getSubmittedAt(), c.getClosedAt(), !show, ls.stream().map(l -> lineView(l, show)).toList());
    }

    /** When {@code show} is false the server leaves out everything that would reveal the expected quantity: the expected figure, the variance, the value and the verdict. */
    static LineView lineView(ScStockCountLine l, boolean show) {
        if (!show) return new LineView(l.getId(), l.getCountId(), l.getInventoryId(), l.getCatalogueItemId(), null, l.getCountedQty(), null, null, null, null, null, null, null, null, null, l.getMovementId() != null);
        return new LineView(l.getId(), l.getCountId(), l.getInventoryId(), l.getCatalogueItemId(), l.getExpectedQty(), l.getCountedQty(), l.getVarianceQty(),
                l.getUnitCost(), l.getVarianceAmount(), l.getReasonCode(), l.getStatus(), l.getReviewReasons(), l.getReviewedByName(),
                l.getReviewedAt(), l.getReviewNote(), l.getMovementId() != null);
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "VALIDATION"); }
    private static HandyFlowException notFound(String what) { return new HandyFlowException(what + " not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
