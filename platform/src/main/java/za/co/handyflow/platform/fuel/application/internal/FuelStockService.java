package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.fuel.domain.model.*;
import za.co.handyflow.platform.fuel.domain.repository.*;
import za.co.handyflow.platform.fuel.dto.*;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Depots, stock adjustments, transfers, reservations and availability (Stage 1A). */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuelStockService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FuelScopeService scope;

    private final FuelTankRepository tankRepository;
    private final FuelDepotRepository depotRepository;
    private final FuelStockMovementRepository movementRepository;
    private final FuelTransferRepository transferRepository;
    private final FuelReservationRepository reservationRepository;
    private final FuelStockLedger ledger;
    private final CrmFacade crmFacade;

    // ── Depots ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DepotResponse> getDepots(TenantId tenantId) {
        Map<UUID, Long> counts = tankRepository.findAllActive(tenantId).stream()
                .filter(t -> t.getDepotId() != null)
                .collect(Collectors.groupingBy(FuelTank::getDepotId, Collectors.counting()));
        return depotRepository.findAllActive(tenantId).stream()
                .map(d -> toResponse(d, counts.getOrDefault(d.getId(), 0L).intValue())).toList();
    }

    @Transactional
    public DepotResponse createDepot(TenantId tenantId, DepotRequest req) {
        if (depotRepository.codeInUse(tenantId, req.code().trim(), null)) {
            throw new ConflictException("Depot code " + req.code().trim().toUpperCase() + " is already in use.");
        }
        FuelDepot created = FuelDepot.create(tenantId, req.name(), req.code(), req.address());
        if (req.supplyingDepotId() != null) created.setSupplier(checkSupplier(tenantId, created.getId(), req.supplyingDepotId()));
        FuelDepot d = depotRepository.save(created);
        return toResponse(d, 0);
    }

    @Transactional
    public DepotResponse updateDepot(TenantId tenantId, UUID id, DepotRequest req) {
        FuelDepot d = findDepot(tenantId, id);
        if (depotRepository.codeInUse(tenantId, req.code().trim(), id)) {
            throw new ConflictException("Depot code " + req.code().trim().toUpperCase() + " is already in use.");
        }
        d.update(req.name(), req.code(), req.address());
        d.setSupplier(req.supplyingDepotId() == null ? null : checkSupplier(tenantId, id, req.supplyingDepotId()));
        return toResponse(depotRepository.save(d), tanksIn(tenantId, id));
    }

    @Transactional
    public void deactivateDepot(TenantId tenantId, UUID id) {
        FuelDepot d = findDepot(tenantId, id);
        if (tanksIn(tenantId, id) > 0) {
            throw new IllegalStateException("Move or deactivate the tanks in this depot first.");
        }
        d.softDelete();
        depotRepository.save(d);
    }

    @Transactional
    public TankResponse placeTank(TenantId tenantId, UUID tankId, TankPlacementRequest req) {
        FuelTank tank = lockTank(tenantId, tankId);
        if (req.depotId() != null) findDepot(tenantId, req.depotId());
        tank.place(req.depotId(), req.safetyStockLitres());
        tankRepository.save(tank);
        return new TankResponse(tank.getId(), tank.getName(), tank.getFuelType(), tank.getCapacityLitres(),
                tank.getCurrentLitres(), tank.getFillPercentage(), tank.isLow(), tank.getLocation(),
                tank.getCreatedAt(), tank.getLowThresholdPct());
    }

    // ── Adjustments and transfers ────────────────────────────────────────────

    @Transactional
    public MovementResponse adjust(TenantId tenantId, UUID tankId, AdjustStockRequest req) {
        FuelTank tank = lockTank(tenantId, tankId);
        if (req.litres().signum() < 0) {
            // Removing fuel by adjustment may not eat into stock reserved for customers.
            ledger.requireUnreserved(tank, req.litres().negate(), BigDecimal.ZERO);
        }
        tank.adjust(req.litres());
        tankRepository.save(tank);
        FuelStockMovement m = ledger.post(tank, FuelStockMovement.Type.ADJUSTMENT, req.litres(),
                "ADJUSTMENT", UUID.randomUUID(), req.reason().trim());
        log.info("Stock adjusted tank={} litres={} reason={}", tank.getName(), req.litres(), req.reason());
        return toResponse(m);
    }

    @Transactional
    public TransferResponse transfer(TenantId tenantId, TransferRequest req) {
        if (req.fromTankId().equals(req.toTankId())) {
            throw new IllegalArgumentException("Choose two different tanks.");
        }
        // Lock in a fixed order so two opposite transfers can never deadlock.
        UUID first = req.fromTankId().compareTo(req.toTankId()) < 0 ? req.fromTankId() : req.toTankId();
        UUID second = first.equals(req.fromTankId()) ? req.toTankId() : req.fromTankId();
        FuelTank a = lockTank(tenantId, first);
        FuelTank b = lockTank(tenantId, second);
        FuelTank from = a.getId().equals(req.fromTankId()) ? a : b;
        FuelTank to   = a.getId().equals(req.toTankId())   ? a : b;
        if (!from.getFuelType().equalsIgnoreCase(to.getFuelType())) {
            throw new IllegalArgumentException("Cannot transfer " + from.getFuelType() + " into a " + to.getFuelType() + " tank.");
        }
        ledger.requireUnreserved(from, req.litres(), BigDecimal.ZERO);
        // Fuel moves at the source tank's cost; the destination's average is recalculated.
        BigDecimal cost = from.getCostPerLitreWac() != null ? from.getCostPerLitreWac() : BigDecimal.ZERO;
        from.removeStock(req.litres());
        to.addStock(req.litres(), cost);
        tankRepository.save(from);
        tankRepository.save(to);
        FuelTransfer t = transferRepository.save(FuelTransfer.of(tenantId, from.getId(), to.getId(),
                req.litres(), req.reason().trim(), null));
        ledger.post(from, FuelStockMovement.Type.TRANSFER_OUT, req.litres().negate(), "TRANSFER", t.getId(), req.reason().trim());
        ledger.post(to, FuelStockMovement.Type.TRANSFER_IN, req.litres(), "TRANSFER", t.getId(), req.reason().trim());
        return new TransferResponse(t.getId(), t.getFromTankId(), t.getToTankId(), t.getLitres(), t.getReason(), t.getCreatedAt());
    }

    /**
     * Undoes a transfer made for a dispatch (the dispatch is reversed). The fuel must still be in the destination tank and not reserved for others,
     * the same rule as reversing a receipt. The transfer is kept and marked reversed, and a reversal line is posted on both tanks.
     */
    @Transactional
    public void reverseTransfer(TenantId tenantId, UUID transferId, String reason) {
        FuelTransfer t = transferRepository.findOne(tenantId, transferId).orElseThrow(() -> new ResourceNotFoundException("Transfer", transferId.toString()));
        UUID first = t.getFromTankId().compareTo(t.getToTankId()) < 0 ? t.getFromTankId() : t.getToTankId();
        UUID second = first.equals(t.getFromTankId()) ? t.getToTankId() : t.getFromTankId();
        FuelTank a = lockTank(tenantId, first);
        FuelTank b = lockTank(tenantId, second);
        FuelTank from = a.getId().equals(t.getFromTankId()) ? a : b;
        FuelTank to = a.getId().equals(t.getToTankId()) ? a : b;
        if (t.isReversed()) throw new IllegalStateException("This transfer has already been reversed.");
        if (to.getCurrentLitres().compareTo(t.getLitres()) < 0) {
            throw new IllegalStateException("Cannot reverse this delivery: " + to.getName() + " holds " + to.getCurrentLitres().toPlainString() + "L but "
                    + t.getLitres().toPlainString() + "L would be taken back. Some of that fuel has already been sold or moved.");
        }
        ledger.requireUnreserved(to, t.getLitres(), BigDecimal.ZERO);
        to.removeStock(t.getLitres());
        from.restoreStock(t.getLitres());
        tankRepository.save(to);
        tankRepository.save(from);
        t.markReversed();
        transferRepository.save(t);
        ledger.post(to, FuelStockMovement.Type.REVERSAL, t.getLitres().negate(), "TRANSFER", t.getId(), reason);
        ledger.post(from, FuelStockMovement.Type.REVERSAL, t.getLitres(), "TRANSFER", t.getId(), reason);
    }

    @Transactional(readOnly = true)
    public Page<TransferResponse> getTransfers(TenantId tenantId, Pageable pageable) { return getTransfers(tenantId, null, pageable); }

    /** {@code allowedTankIds} null means no depot limit; otherwise only transfers with an end on one of those tanks. */
    @Transactional(readOnly = true)
    public Page<TransferResponse> getTransfers(TenantId tenantId, Set<UUID> allowedTankIds, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        return (allowedTankIds == null ? transferRepository.findAllForTenant(tenantId, pageable) : transferRepository.findInvolving(tenantId, allowedTankIds, pageable))
                .map(t -> new TransferResponse(t.getId(), t.getFromTankId(), t.getToTankId(), t.getLitres(), t.getReason(), t.getCreatedAt(), t.getReversedAt()));
    }

    // ── Reservations ─────────────────────────────────────────────────────────

    @Transactional
    public ReservationResponse reserve(TenantId tenantId, ReservationRequest req, UUID actingUserId) {
        FuelTank tank = lockTank(tenantId, req.tankId());
        if (req.customerId() != null && !crmFacade.customerExists(tenantId, req.customerId())) {
            throw new ResourceNotFoundException("Customer", req.customerId().toString());
        }
        if (req.expiresAt() != null && !req.expiresAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("The expiry must be in the future.");
        }
        BigDecimal atp = availableToPromise(tank);
        if (req.litres().compareTo(atp) > 0) {
            throw new IllegalStateException("Only " + atp.toPlainString() + "L of " + tank.getName()
                    + " is available to promise (stock less reservations and safety stock).");
        }
        FuelReservation r = reservationRepository.save(FuelReservation.create(tenantId, tank.getId(), req.litres(),
                req.customerId(), req.referenceType(), req.referenceId(), req.expiresAt(), req.note(), actingUserId));
        return toResponse(r);
    }

    @Transactional
    public ReservationResponse releaseReservation(TenantId tenantId, UUID id) {
        FuelReservation r = reservationRepository.findOwned(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation", id.toString()));
        r.release();
        return toResponse(reservationRepository.save(r));
    }

    @Transactional(readOnly = true)
    public Page<ReservationResponse> getReservations(TenantId tenantId, Pageable pageable) { return getReservations(tenantId, null, pageable); }

    @Transactional(readOnly = true)
    public Page<ReservationResponse> getReservations(TenantId tenantId, Set<UUID> allowedTankIds, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        return (allowedTankIds == null ? reservationRepository.findAllForTenant(tenantId, pageable) : reservationRepository.findForTanks(tenantId, allowedTankIds, pageable)).map(this::toResponse);
    }

    // ── Availability and ledger ──────────────────────────────────────────────

    @Transactional(readOnly = true)
    public AvailabilityResponse getAvailability(TenantId tenantId) { return getAvailability(tenantId, null); }

    /** {@code allowedDepotIds} null means no depot limit; otherwise only tanks in those depots, and depot totals for them. */
    @Transactional(readOnly = true)
    public AvailabilityResponse getAvailability(TenantId tenantId, Set<UUID> allowedDepotIds) {
        Instant now = Instant.now();
        Map<UUID, BigDecimal> reserved = new HashMap<>();
        for (Object[] row : reservationRepository.sumLiveByTank(tenantId, now)) {
            reserved.put((UUID) row[0], (BigDecimal) row[1]);
        }
        Map<UUID, String> depotNames = depotRepository.findAllActive(tenantId).stream()
                .collect(Collectors.toMap(FuelDepot::getId, FuelDepot::getName));
        List<AvailabilityResponse.TankLine> lines = new ArrayList<>();
        for (FuelTank t : tankRepository.findAllActive(tenantId)) {
            if (allowedDepotIds != null && (t.getDepotId() == null || !allowedDepotIds.contains(t.getDepotId()))) continue;
            BigDecimal res = reserved.getOrDefault(t.getId(), BigDecimal.ZERO);
            BigDecimal ledgerBalance = movementRepository.sumForTank(tenantId, t.getId());
            lines.add(new AvailabilityResponse.TankLine(t.getId(), t.getName(), t.getFuelType(), t.getDepotId(),
                    t.getCurrentLitres(), res, t.getSafetyStockLitres(), atp(t.getCurrentLitres(), res, t.getSafetyStockLitres()),
                    ledgerBalance, ledgerBalance.compareTo(t.getCurrentLitres()) == 0));
        }
        record Key(UUID depot, String fuel) {}
        Map<Key, List<AvailabilityResponse.TankLine>> grouped = lines.stream()
                .filter(l -> l.depotId() != null)
                .collect(Collectors.groupingBy(l -> new Key(l.depotId(), l.fuelType()), LinkedHashMap::new, Collectors.toList()));
        List<AvailabilityResponse.DepotLine> depots = grouped.entrySet().stream().map(e -> {
            BigDecimal ph = sum(e.getValue(), AvailabilityResponse.TankLine::physical);
            BigDecimal rs = sum(e.getValue(), AvailabilityResponse.TankLine::reserved);
            BigDecimal ss = sum(e.getValue(), AvailabilityResponse.TankLine::safetyStock);
            BigDecimal at = sum(e.getValue(), AvailabilityResponse.TankLine::availableToPromise);
            return new AvailabilityResponse.DepotLine(e.getKey().depot(), depotNames.getOrDefault(e.getKey().depot(), "Depot"),
                    e.getKey().fuel(), ph, rs, ss, at);
        }).toList();
        return new AvailabilityResponse(lines, depots);
    }

    @Transactional(readOnly = true)
    public Page<MovementResponse> getLedger(TenantId tenantId, UUID tankId, Pageable pageable) { return getLedger(tenantId, tankId, null, pageable); }

    /** {@code allowedTankIds} null means no depot limit. With a tank given the caller has already checked that tank against the limit. */
    @Transactional(readOnly = true)
    public Page<MovementResponse> getLedger(TenantId tenantId, UUID tankId, Set<UUID> allowedTankIds, Pageable pageable) {
        if (tankId == null && allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        Page<FuelStockMovement> page = tankId != null ? movementRepository.findByTank(tenantId, tankId, pageable)
                : allowedTankIds == null ? movementRepository.findAllForTenant(tenantId, pageable)
                : movementRepository.findByTanks(tenantId, allowedTankIds, pageable);
        return page.map(this::toResponse);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    static BigDecimal atp(BigDecimal physical, BigDecimal reserved, BigDecimal safety) {
        return physical.subtract(reserved).subtract(safety).max(BigDecimal.ZERO);
    }

    private BigDecimal availableToPromise(FuelTank tank) {
        return atp(tank.getCurrentLitres(), ledger.reserved(tank.getTenantId(), tank.getId()), tank.getSafetyStockLitres());
    }

    private static BigDecimal sum(List<AvailabilityResponse.TankLine> l, java.util.function.Function<AvailabilityResponse.TankLine, BigDecimal> f) {
        return l.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private FuelTank lockTank(TenantId tenantId, UUID id) {
        return FuelScopeGuard.tank(scope, tankRepository.findActiveByIdForUpdate(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Tank", id.toString())));
    }

    /** The supplier must be an active depot of this company, and the chain of suppliers must not loop back to this depot. */
    private UUID checkSupplier(TenantId tenantId, UUID depotId, UUID supplierId) {
        if (supplierId.equals(depotId)) throw new IllegalArgumentException("A depot cannot supply itself.");
        FuelDepot next = findDepot(tenantId, supplierId);
        Set<UUID> seen = new HashSet<>();
        seen.add(depotId);
        while (next != null) {
            if (!seen.add(next.getId())) throw new IllegalArgumentException("That would make the supply chain loop back on itself.");
            UUID up = next.getSupplyingDepotId();
            next = up == null ? null : depotRepository.findActiveById(tenantId, up).orElse(null);
        }
        return supplierId;
    }

    private FuelDepot findDepot(TenantId tenantId, UUID id) {
        return depotRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Depot", id.toString()));
    }

    private int tanksIn(TenantId tenantId, UUID depotId) {
        return (int) tankRepository.findAllActive(tenantId).stream().filter(t -> depotId.equals(t.getDepotId())).count();
    }

    private DepotResponse toResponse(FuelDepot d, int tanks) {
        return new DepotResponse(d.getId(), d.getName(), d.getCode(), d.getAddress(), d.isActive(), tanks, d.getCreatedAt(), d.getSupplyingDepotId());
    }

    private MovementResponse toResponse(FuelStockMovement m) {
        return new MovementResponse(m.getId(), m.getTankId(), m.getMovementType().name(), m.getLitresDelta(), m.getBalanceAfter(),
                m.getSourceType(), m.getSourceId(), m.getReason(), m.getCreatedBy(), m.getCreatedAt());
    }

    private ReservationResponse toResponse(FuelReservation r) {
        return new ReservationResponse(r.getId(), r.getTankId(), r.getLitres(), r.getCustomerId(), r.getReferenceType(),
                r.getReferenceId(), r.getStatus(), r.getExpiresAt(), r.getNote(), r.getCreatedAt(), r.getClosedAt());
    }
}
