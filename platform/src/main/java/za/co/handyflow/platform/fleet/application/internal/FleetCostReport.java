package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Running cost of the fleet over a period, split by cost type. Pure: the service gathers the figures,
 * this adds them up. Records are public so JSON and Thymeleaf can read them.
 */
public record FleetCostReport(
        LocalDate from,
        LocalDate to,
        List<Row> rows,
        Map<Category, BigDecimal> categoryTotals,
        Map<Category, BigDecimal> categoryShares,   // percent of the fleet total, one decimal
        BigDecimal fleetTotal,
        int fleetKm,
        BigDecimal fleetCostPerKm                    // null when no km were driven
) {

    public enum Category { SERVICE, FUEL, TYRES, BATTERIES, INSURANCE, ACCIDENT }

    /** What the service hands in for one vehicle. */
    public record VehicleInput(UUID id, String registration, String make, String model, int km,
                               Map<Category, BigDecimal> costs) {}

    public record Row(UUID vehicleId, String registration, String make, String model, int km,
                      Map<Category, BigDecimal> costs, BigDecimal total, BigDecimal costPerKm) {}

    /** Vehicles with no cost and no km in the period are left out. Worst cost per km first; no-km vehicles last. */
    public static FleetCostReport build(LocalDate from, LocalDate to, List<VehicleInput> vehicles) {
        List<Row> rows = new ArrayList<>();
        Map<Category, BigDecimal> totals = zero();
        int fleetKm = 0;

        for (VehicleInput v : vehicles) {
            Map<Category, BigDecimal> costs = zero();
            BigDecimal total = BigDecimal.ZERO;
            for (Category c : Category.values()) {
                BigDecimal amount = v.costs() == null ? null : v.costs().get(c);
                BigDecimal a = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
                costs.put(c, a);
                total = total.add(a);
            }
            if (total.signum() == 0 && v.km() <= 0) continue;
            for (Category c : Category.values()) totals.merge(c, costs.get(c), BigDecimal::add);
            fleetKm += Math.max(0, v.km());
            rows.add(new Row(v.id(), v.registration(), v.make(), v.model(), Math.max(0, v.km()), costs, total,
                    perKm(total, v.km())));
        }

        rows.sort(Comparator.comparing(Row::costPerKm, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Row::total, Comparator.reverseOrder()));

        BigDecimal fleetTotal = totals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Category, BigDecimal> shares = new EnumMap<>(Category.class);
        for (Category c : Category.values()) {
            shares.put(c, fleetTotal.signum() == 0 ? BigDecimal.ZERO
                    : totals.get(c).multiply(BigDecimal.valueOf(100)).divide(fleetTotal, 1, RoundingMode.HALF_UP));
        }
        return new FleetCostReport(from, to, List.copyOf(rows), totals, shares, fleetTotal, fleetKm,
                perKm(fleetTotal, fleetKm));
    }

    private static BigDecimal perKm(BigDecimal total, int km) {
        // null, not zero: "no km recorded" is a different fact from "free to run"
        return km > 0 ? total.divide(BigDecimal.valueOf(km), 2, RoundingMode.HALF_UP) : null;
    }

    private static Map<Category, BigDecimal> zero() {
        Map<Category, BigDecimal> m = new EnumMap<>(Category.class);
        for (Category c : Category.values()) m.put(c, BigDecimal.ZERO.setScale(2));
        return m;
    }
}
