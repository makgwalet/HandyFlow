package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.InsufficientStockException;
import za.co.handyflow.platform.supplychain.application.StockFacade;
import za.co.handyflow.platform.supplychain.domain.model.ScInventory;
import za.co.handyflow.platform.supplychain.domain.model.ScStockLocation;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;
import za.co.handyflow.platform.supplychain.domain.repository.ScInventoryRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockLocationRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockMovementRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class StockFacadeImpl implements StockFacade {

    private static final String SALE_REF = "POS_SALE";
    private static final String MIGRATION_REF = "POS_MIGRATION";

    private final ScInventoryRepository     inventoryRepo;
    private final ScStockMovementRepository movementRepo;
    private final ScStockLocationRepository locationRepo;

    @Override
    @Transactional
    public UUID storeLocation(TenantId tenantId) {
        UUID tid = tenantId.getValue();
        List<ScStockLocation> stores = locationRepo.findActiveStores(tid);
        if (stores.isEmpty()) {
            boolean tenantHasDefault = locationRepo.findActiveByTenantId(tid).stream().anyMatch(ScStockLocation::isDefault);
            locationRepo.insertMainStoreIfAbsent(UUID.randomUUID(), tid, !tenantHasDefault);
            stores = locationRepo.findActiveStores(tid);
        }
        if (stores.isEmpty()) {
            throw new BusinessException("A stock location named 'Main store' already exists but is not an active store. "
                    + "Make it an active store location, or create a store location with another name.");
        }
        return stores.get(0).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> existingStoreLocation(TenantId tenantId) {
        return locationRepo.findActiveStores(tenantId.getValue()).stream().findFirst().map(ScStockLocation::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockRow> stockAt(TenantId tenantId, UUID locationId) {
        return inventoryRepo.findByTenantIdAndLocation(tenantId.getValue(), locationId).stream().map(StockFacadeImpl::row).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StockRow> stockOf(TenantId tenantId, UUID locationId, UUID catalogueItemId) {
        return inventoryRepo.findByTenantIdAndLocationIdAndCatalogueItemId(tenantId.getValue(), locationId, catalogueItemId)
                .map(StockFacadeImpl::row);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<List<MovementRow>> movements(TenantId tenantId, UUID inventoryId, int max) {
        return inventoryRepo.findByTenantIdAndId(tenantId.getValue(), inventoryId).map(inv ->
                movementRepo.findByInventoryId(inv.getId(), org.springframework.data.domain.PageRequest.of(0, Math.max(1, Math.min(max, 500))))
                        .getContent().stream()
                        .map(m -> new MovementRow(m.getId(), m.getMovementType(), m.getQtyChange(), m.getQtyBefore(), m.getQtyAfter(),
                                m.getUnitCost(), m.getReferenceType(), m.getReferenceId(), m.getReferenceNumber(),
                                m.getNotes(), m.getCreatedBy(), m.getCreatedAt()))
                        .toList());
    }

    private static StockRow row(ScInventory i) {
        return new StockRow(i.getId(), i.getCatalogueItemId(), i.getQtyOnHand(), i.getAvgCost(),
                i.getReorderPoint(), i.getReorderQty(), i.getBinLocation(), i.getUpdatedAt());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasPosMovements(TenantId tenantId) {
        return movementRepo.countPosMovements(tenantId.getValue()) > 0;
    }

    @Override
    @Transactional
    public OpeningResult openBalances(TenantId tenantId, UUID locationId, List<OpeningLine> lines, UUID userId, String userName) {
        UUID tid = tenantId.getValue();
        int applied = 0;
        int already = 0;
        List<UUID> conflicts = new ArrayList<>();
        List<OpeningLine> ordered = lines.stream()
                .sorted(java.util.Comparator.comparing(OpeningLine::catalogueItemId)).toList();
        for (OpeningLine line : ordered) {
            if (line.qty() == null || line.qty().signum() <= 0) throw new BusinessException("Opening quantity must be above zero");
            inventoryRepo.upsertInventoryRow(UUID.randomUUID(), tid, locationId, line.catalogueItemId());
            ScInventory inv = inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tid, locationId, line.catalogueItemId())
                    .orElseThrow();
            if (movementRepo.findOneByReference(tid, inv.getId(), MIGRATION_REF, line.catalogueItemId(), "OPENING").isPresent()) {
                already++;
                continue;
            }
            if (inv.getQtyOnHand().signum() != 0) {
                conflicts.add(line.catalogueItemId());
                continue;
            }
            BigDecimal cost = line.unitCost() == null ? BigDecimal.ZERO : line.unitCost();
            ScStockMovement mv = ScStockMovement.record(tid, inv, "OPENING", line.qty(), cost,
                    MIGRATION_REF, line.catalogueItemId(), "POS stock migration", userId, userName);
            inv.adjustQty(line.qty(), cost);
            if (inv.getReorderPoint().signum() == 0 && line.reorderLevel() != null && line.reorderLevel().signum() > 0) {
                inv.setReorderLevels(line.reorderLevel(), line.reorderQty());
            }
            inventoryRepo.save(inv);
            movementRepo.save(mv);
            applied++;
        }
        return new OpeningResult(applied, already, conflicts);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Availability> availability(TenantId tenantId, UUID locationId, Collection<UUID> catalogueItemIds) {
        Map<UUID, Availability> out = new HashMap<>();
        for (UUID item : catalogueItemIds) {
            inventoryRepo.findByTenantIdAndLocationIdAndCatalogueItemId(tenantId.getValue(), locationId, item)
                    .ifPresent(i -> out.put(item, new Availability(item, i.getQtyOnHand(), i.getAvgCost())));
        }
        return out;
    }

    @Override
    @Transactional
    public List<Issued> issueForSale(TenantId tenantId, UUID locationId, UUID saleId, String saleNumber,
                                     List<Line> lines, boolean allowNegative, UUID userId, String userName) {
        UUID tid = tenantId.getValue();
        List<Line> merged = StockLines.merge(lines);

        // Pass 1: lock every row in item order and decide. Nothing is written yet.
        record Work(Line line, ScInventory inv, ScStockMovement earlier) {}
        List<Work> work = new ArrayList<>();
        List<Shortage> shortages = new ArrayList<>();
        for (Line line : merged) {
            Optional<ScInventory> row = inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tid, locationId, line.catalogueItemId());
            if (row.isEmpty() && allowNegative) {
                inventoryRepo.upsertInventoryRow(UUID.randomUUID(), tid, locationId, line.catalogueItemId());
                row = inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tid, locationId, line.catalogueItemId());
            }
            if (row.isEmpty()) {
                shortages.add(new Shortage(line.catalogueItemId(), BigDecimal.ZERO, line.qty()));
                continue;
            }
            ScInventory inv = row.get();
            ScStockMovement earlier = movementRepo
                    .findOneByReference(tid, inv.getId(), SALE_REF, saleId, "SALE").orElse(null);
            if (earlier == null && !allowNegative && inv.getQtyOnHand().compareTo(line.qty()) < 0) {
                shortages.add(new Shortage(line.catalogueItemId(), inv.getQtyOnHand(), line.qty()));
                continue;
            }
            work.add(new Work(line, inv, earlier));
        }
        if (!shortages.isEmpty()) throw new InsufficientStockException(shortages);

        // Pass 2: write. A line already issued for this sale is reported, not repeated.
        List<Issued> out = new ArrayList<>();
        for (Work w : work) {
            if (w.earlier() != null) {
                out.add(new Issued(w.line().catalogueItemId(), w.earlier().getQtyChange().negate(), w.earlier().getUnitCost()));
                continue;
            }
            BigDecimal cost = w.inv().getAvgCost();
            ScStockMovement mv = ScStockMovement.record(tid, w.inv(), "SALE", w.line().qty().negate(), cost,
                    SALE_REF, saleId, saleNumber, userId, userName);
            w.inv().adjustQty(w.line().qty().negate(), null);
            inventoryRepo.save(w.inv());
            movementRepo.save(mv);
            out.add(new Issued(w.line().catalogueItemId(), w.line().qty(), cost));
        }
        return out;
    }

    @Override
    @Transactional
    public void returnToStock(TenantId tenantId, UUID locationId, ReturnKind kind, UUID returnId, String returnNumber,
                              UUID saleId, List<Line> lines, Disposition disposition, UUID userId, String userName) {
        UUID tid = tenantId.getValue();
        String refType = kind.referenceType();
        for (Line line : StockLines.merge(lines)) {
            inventoryRepo.upsertInventoryRow(UUID.randomUUID(), tid, locationId, line.catalogueItemId());
            ScInventory inv = inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tid, locationId, line.catalogueItemId())
                    .orElseThrow();
            if (movementRepo.findOneByReference(tid, inv.getId(), refType, returnId, "RETURN_IN").isPresent()) continue; // replay

            BigDecimal cost = saleId == null ? inv.getAvgCost()
                    : movementRepo.findOneByReference(tid, inv.getId(), SALE_REF, saleId, "SALE")
                        .map(ScStockMovement::getUnitCost).orElse(inv.getAvgCost());

            ScStockMovement in = ScStockMovement.record(tid, inv, "RETURN_IN", line.qty(), cost,
                    refType, returnId, returnNumber, userId, userName);
            inv.adjustQty(line.qty(), cost);
            movementRepo.save(in);
            if (disposition == Disposition.DAMAGED) {
                ScStockMovement waste = ScStockMovement.record(tid, inv, "WASTE", line.qty().negate(), cost,
                        refType, returnId, returnNumber, userId, userName);
                inv.adjustQty(line.qty().negate(), null);
                movementRepo.save(waste);
            }
            inventoryRepo.save(inv);
        }
    }
}
