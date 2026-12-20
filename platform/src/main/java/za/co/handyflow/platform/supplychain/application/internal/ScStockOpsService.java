package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;
import za.co.handyflow.platform.supplychain.domain.model.ScInventory;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;
import za.co.handyflow.platform.supplychain.domain.repository.ScInventoryRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockLocationRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockMovementRepository;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * SC-6: moving stock between locations and adjusting it by hand, each with a reason, a number, a stock-ledger entry and an audit
 * line. Stock never goes below zero here (the older receipt and sale paths only warn). Rows are locked in a fixed order so two
 * people moving stock the opposite way cannot deadlock.
 */
@Service
@RequiredArgsConstructor
public class ScStockOpsService {

    public record Request(UUID catalogueItemId, UUID fromLocationId, UUID toLocationId, String kind, BigDecimal qty, String reason) {}
    public record Result(String number, String type, BigDecimal qtyChange, BigDecimal qtyAfter) {}

    private final ScInventoryRepository inventory;
    private final ScStockMovementRepository movements;
    private final ScStockLocationRepository locations;
    private final TenantSequenceService sequences;
    private final AuditTrailFacade trail;

    @Transactional
    public Result transfer(TenantId t, UUID userId, String userName, Request req) {
        UUID tid = t.getValue();
        if (req == null || req.catalogueItemId() == null) throw bad("Choose the item");
        requireLocation(tid, req.fromLocationId()); requireLocation(tid, req.toLocationId());
        if (req.fromLocationId() != null && req.fromLocationId().equals(req.toLocationId())) throw bad("The stock is already at that location");
        // Make sure both rows exist, then lock them in a fixed order (by location id).
        inventory.upsertInventoryRow(UUID.randomUUID(), tid, req.fromLocationId(), req.catalogueItemId());
        inventory.upsertInventoryRow(UUID.randomUUID(), tid, req.toLocationId(), req.catalogueItemId());
        boolean fromFirst = req.fromLocationId().compareTo(req.toLocationId()) < 0;
        ScInventory a = lock(tid, fromFirst ? req.fromLocationId() : req.toLocationId(), req.catalogueItemId());
        ScInventory b = lock(tid, fromFirst ? req.toLocationId() : req.fromLocationId(), req.catalogueItemId());
        ScInventory from = fromFirst ? a : b, to = fromFirst ? b : a;

        String problem = ScStockOpsRules.transferProblem(req.fromLocationId(), req.toLocationId(), req.qty(), from.getQtyOnHand(), from.getQtyReserved(), req.reason());
        if (problem != null) throw bad(problem);

        String number = "TRF-" + String.format("%05d", sequences.nextValue(t, "TRANSFER"));
        UUID ref = UUID.randomUUID();
        BigDecimal cost = from.getAvgCost();
        ScStockMovement out = ScStockMovement.record(tid, from, "TRANSFER_OUT", req.qty().negate(), cost, "TRANSFER", ref, number, userId, userName);
        from.adjustQty(req.qty().negate(), null);
        ScStockMovement in = ScStockMovement.record(tid, to, "TRANSFER_IN", req.qty(), cost, "TRANSFER", ref, number, userId, userName);
        to.adjustQty(req.qty(), cost);   // the receiving location's average cost blends in the cost it came with
        inventory.save(from); inventory.save(to); movements.save(out); movements.save(in);
        trail.record(t, "SCM_STOCK_TRANSFERRED", "STOCK_TRANSFER", ref, null,
                Map.of("number", number, "item", req.catalogueItemId().toString(), "qty", req.qty(), "from", req.fromLocationId().toString(),
                        "to", req.toLocationId().toString(), "reason", req.reason().trim()));
        return new Result(number, "TRANSFER", req.qty(), to.getQtyOnHand());
    }

    @Transactional
    public Result adjust(TenantId t, UUID userId, String userName, Request req) {
        UUID tid = t.getValue();
        if (req == null || req.catalogueItemId() == null) throw bad("Choose the item");
        requireLocation(tid, req.fromLocationId());
        inventory.upsertInventoryRow(UUID.randomUUID(), tid, req.fromLocationId(), req.catalogueItemId());
        ScInventory inv = lock(tid, req.fromLocationId(), req.catalogueItemId());
        String problem = ScStockOpsRules.adjustmentProblem(req.kind(), req.qty(), inv.getQtyOnHand(), req.reason());
        if (problem != null) throw bad(problem);

        BigDecimal delta = ScStockOpsRules.signed(req.kind(), req.qty());
        String type = ScStockOpsRules.movementType(req.kind());
        String number = "ADJ-" + String.format("%05d", sequences.nextValue(t, "STOCK_ADJUSTMENT"));
        UUID ref = UUID.randomUUID();
        BigDecimal before = inv.getQtyOnHand();
        ScStockMovement mv = ScStockMovement.record(tid, inv, type, delta, inv.getAvgCost(), "ADJUSTMENT", ref, number, userId, userName);
        inv.adjustQty(delta, null);   // a manual adjustment never changes the average cost
        inventory.save(inv); movements.save(mv);
        trail.record(t, "SCM_STOCK_ADJUSTED", "STOCK_ADJUSTMENT", ref, Map.of("qtyOnHand", before),
                Map.of("number", number, "type", type, "qty", delta, "qtyOnHand", inv.getQtyOnHand(), "reason", req.reason().trim(),
                        "item", req.catalogueItemId().toString(), "location", req.fromLocationId().toString()));
        return new Result(number, type, delta, inv.getQtyOnHand());
    }

    private ScInventory lock(UUID tid, UUID location, UUID item) {
        return inventory.lockByTenantIdAndLocationIdAndCatalogueItemId(tid, location, item).orElseThrow(() -> bad("Stock record not found"));
    }

    private void requireLocation(UUID tid, UUID location) {
        if (location == null || locations.findActiveByTenantIdAndId(tid, location).isEmpty()) throw bad("Choose an active stock location");
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "STOCK_OPERATION_INVALID"); }
}
