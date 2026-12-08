package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.Category;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.VehicleInput;
import za.co.handyflow.platform.fleet.domain.model.TyreFitment;
import za.co.handyflow.platform.fleet.domain.model.TyreRetread;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.*;
import za.co.handyflow.platform.fleet.dto.VehicleCostSummaryResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * What the fleet costs to run, for any period.
 * <p>
 * One grouped query per cost type for the whole tenant (not one query per vehicle), and no cap on fleet size.
 * Cost types counted: workshop and service spend, fuel, tyres (purchase at first fitment, plus retreads),
 * batteries (purchase at first installation), insurance (premium spread over the policy days) and accident
 * repairs that have no completed repair work order.
 * <p>
 * NOT counted, because Fleet holds no record of them yet: tolls, fines, licence fees, and depreciation or lease.
 * <p>
 * Kilometres are the completed-trip distance in the period.
 */
@Service
@RequiredArgsConstructor
public class FleetCostService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final LocalDate BEGINNING = LocalDate.of(2000, 1, 1);
    private static final int PAGE = 500;

    private final VehicleRepository vehicleRepository;
    private final VehicleServiceRepository serviceRepository;
    private final FuelFillupRepository fuelFillupRepository;
    private final TripRepository tripRepository;
    private final TyreFitmentRepository tyreFitmentRepository;
    private final TyreRetreadRepository tyreRetreadRepository;
    private final BatteryInstallationRepository batteryInstallationRepository;
    private final VehicleInsuranceRepository insuranceRepository;
    private final AccidentRepository accidentRepository;

    /** The cost report for [from, to], both days included. */
    @Transactional(readOnly = true)
    public FleetCostReport report(TenantId tenantId, LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new BusinessException("Choose a start and an end date.");
        if (to.isBefore(from)) throw new BusinessException("The end date is before the start date.");
        if (from.plusYears(5).isBefore(to)) throw new BusinessException("Choose a period of five years or less.");
        return build(tenantId, from, to, null);
    }

    @Transactional(readOnly = true)
    public VehicleCostSummaryResponse getCostSummary(TenantId tenantId, UUID vehicleId) {
        vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
        return build(tenantId, BEGINNING, LocalDate.now(SAST), Set.of(vehicleId)).rows().stream()
                .findFirst()
                .map(FleetCostService::toSummary)
                .orElseGet(() -> emptySummary(tenantId, vehicleId));
    }

    /** All-time summary for every vehicle, most expensive per km first. */
    @Transactional(readOnly = true)
    public List<VehicleCostSummaryResponse> getFleetCostSummary(TenantId tenantId) {
        return build(tenantId, BEGINNING, LocalDate.now(SAST), null).rows().stream()
                .map(FleetCostService::toSummary).toList();
    }

    // ── gathering ────────────────────────────────────────────────────────────

    private FleetCostReport build(TenantId tenantId, LocalDate from, LocalDate to, Set<UUID> only) {
        var fromInstant = from.atStartOfDay(SAST).toInstant();
        var toInstant = to.plusDays(1).atStartOfDay(SAST).toInstant(); // exclusive

        Map<UUID, Map<Category, BigDecimal>> costs = new HashMap<>();
        add(costs, Category.SERVICE, serviceRepository.sumCostByVehicleInRange(tenantId, from, to), only);
        add(costs, Category.FUEL, fuelFillupRepository.sumCostByVehicleInRange(tenantId.getValue(), from, to), only);
        add(costs, Category.TYRES, tyreFitmentRepository.sumFirstFitmentPriceByVehicle(tenantId, fromInstant, toInstant), only);
        addRetreads(costs, tenantId, from, to, only);
        add(costs, Category.BATTERIES, batteryInstallationRepository.sumFirstInstallPriceByVehicle(tenantId, fromInstant, toInstant), only);
        add(costs, Category.ACCIDENT, accidentRepository.sumUncoveredRepairCostByVehicle(tenantId, fromInstant, toInstant), only);
        for (var p : insuranceRepository.findOverlapping(tenantId, from, to)) {
            if (only != null && !only.contains(p.getVehicleId())) continue;
            BigDecimal part = CostRules.prorate(p.getPremium(), p.getPolicyStart(), p.getPolicyExpiry(), from, to);
            if (part.signum() != 0) costs.computeIfAbsent(p.getVehicleId(), k -> new EnumMap<>(Category.class))
                    .merge(Category.INSURANCE, part, BigDecimal::add);
        }

        Map<UUID, Integer> km = new HashMap<>();
        for (Object[] r : tripRepository.sumDistanceKmByVehicleInRange(tenantId, fromInstant, toInstant)) {
            km.put((UUID) r[0], ((Number) r[1]).intValue());
        }

        List<VehicleInput> inputs = new ArrayList<>();
        int page = 0;
        Page<Vehicle> vehicles;
        do {
            vehicles = vehicleRepository.findAllActive(tenantId, PageRequest.of(page++, PAGE));
            for (Vehicle v : vehicles.getContent()) {
                if (only != null && !only.contains(v.getId())) continue;
                inputs.add(new VehicleInput(v.getId(), v.getRegistration(), v.getMake(), v.getModel(),
                        km.getOrDefault(v.getId(), 0), costs.getOrDefault(v.getId(), Map.of())));
            }
        } while (vehicles.hasNext());

        return FleetCostReport.build(from, to, inputs);
    }

    private void addRetreads(Map<UUID, Map<Category, BigDecimal>> costs, TenantId tenantId,
                             LocalDate from, LocalDate to, Set<UUID> only) {
        List<TyreRetread> retreads = tyreRetreadRepository.findPricedInRange(tenantId, from, to);
        if (retreads.isEmpty()) return;
        Set<UUID> tyreIds = new HashSet<>();
        retreads.forEach(r -> tyreIds.add(r.getTyreId()));
        Map<UUID, List<CostRules.Span>> spans = new HashMap<>();
        for (TyreFitment f : tyreFitmentRepository.findByTyres(tenantId, tyreIds)) {
            spans.computeIfAbsent(f.getTyreId(), k -> new ArrayList<>())
                    .add(new CostRules.Span(f.getVehicleId(), f.getFittedAt().atZone(SAST).toLocalDate()));
        }
        for (TyreRetread r : retreads) {
            UUID vehicleId = CostRules.vehicleForDate(spans.getOrDefault(r.getTyreId(), List.of()), r.getRetreadedAt());
            if (vehicleId == null || (only != null && !only.contains(vehicleId))) continue;
            costs.computeIfAbsent(vehicleId, k -> new EnumMap<>(Category.class))
                    .merge(Category.TYRES, r.getCost(), BigDecimal::add);
        }
    }

    private static void add(Map<UUID, Map<Category, BigDecimal>> costs, Category category,
                            List<Object[]> rows, Set<UUID> only) {
        for (Object[] r : rows) {
            UUID vehicleId = (UUID) r[0];
            if (only != null && !only.contains(vehicleId)) continue;
            BigDecimal amount = (BigDecimal) r[1];
            costs.computeIfAbsent(vehicleId, k -> new EnumMap<>(Category.class)).merge(category, amount, BigDecimal::add);
        }
    }

    private static VehicleCostSummaryResponse toSummary(FleetCostReport.Row r) {
        BigDecimal service = r.costs().get(Category.SERVICE);
        BigDecimal fuel = r.costs().get(Category.FUEL);
        BigDecimal other = r.total().subtract(service).subtract(fuel);
        return new VehicleCostSummaryResponse(r.vehicleId(), r.registration(), r.make(), r.model(),
                service, fuel, r.total(), r.km(), r.costPerKm(), other);
    }

    private VehicleCostSummaryResponse emptySummary(TenantId tenantId, UUID vehicleId) {
        Vehicle v = vehicleRepository.findActiveById(tenantId, vehicleId).orElseThrow();
        BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return new VehicleCostSummaryResponse(v.getId(), v.getRegistration(), v.getMake(), v.getModel(),
                zero, zero, zero, 0, null, zero);
    }
}
