package za.co.handyflow.platform.agriculture.application.internal;

import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.LedgerRow;
import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.RevenueRow;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules;
import za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.UnitProfit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What actually happened to a farm's LIVESTOCK inside a date range, in the same categories the Profitability screen uses. Pure: it is given
 * what the loader read, so every figure here can be tested without a database.
 * <p>
 * What counts, each dated inside the range: feed and health costs of the farm's animals and groups; the purchase price of an animal bought in
 * the range (breeding stock is capital and is left out, as on Profitability); cost-ledger entries aimed at an animal, a group or an enterprise;
 * and revenue of sales aimed at those. Crop cycles are NOT counted here (they belong to season budgets), so nothing is counted in both.
 * A ledger reversal counts on its own date, so a reversal dated in a later range is a negative cost in that later range.
 */
public final class AgPeriodActuals {

    private AgPeriodActuals() {}

    public record AnimalIn(UUID id, UUID enterpriseId, boolean breedingStock, LocalDate acquisitionDate, BigDecimal acquisitionCost) {}

    public record GroupIn(UUID id, UUID enterpriseId) {}

    /** A feed or health total: exactly one of the two ids is set. */
    public record CostRow(UUID animalId, UUID groupId, BigDecimal amount) {}

    /**
     * @param units         one row per animal, group or enterprise that has money in the range (amounts in the Profitability categories)
     * @param enterpriseOf  the enterprise of each animal, group and (for an enterprise) itself; a value may be null (no enterprise)
     * @param leftOutCropRows how many ledger or sales rows were aimed at crop cycles and so left out
     */
    public record Result(List<UnitProfit> units, Map<UUID, UUID> enterpriseOf, int leftOutCropRows) {}

    private static final class Acc {
        BigDecimal revenue = BigDecimal.ZERO, recorded = BigDecimal.ZERO, labour = BigDecimal.ZERO, equipment = BigDecimal.ZERO, fuel = BigDecimal.ZERO, other = BigDecimal.ZERO;
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static Result build(LocalDate from, LocalDate to, List<AnimalIn> animals, List<GroupIn> groups, List<CostRow> feed, List<CostRow> health,
                               List<LedgerRow> ledger, List<RevenueRow> revenue) {
        Map<UUID, UUID> enterpriseOf = new HashMap<>();
        Map<String, Acc> money = new LinkedHashMap<>();
        Map<String, String> typeOf = new HashMap<>();
        Map<String, UUID> idOf = new HashMap<>();
        for (AnimalIn a : animals) enterpriseOf.put(a.id(), a.enterpriseId());
        for (GroupIn g : groups) enterpriseOf.put(g.id(), g.enterpriseId());

        for (CostRow r : feed) addRecorded(money, typeOf, idOf, r);
        for (CostRow r : health) addRecorded(money, typeOf, idOf, r);
        for (AnimalIn a : animals) {
            if (a.breedingStock() || a.acquisitionCost() == null || a.acquisitionDate() == null) continue;
            if (a.acquisitionDate().isBefore(from) || a.acquisitionDate().isAfter(to)) continue;
            acc(money, typeOf, idOf, "ANIMAL", a.id()).recorded = acc(money, typeOf, idOf, "ANIMAL", a.id()).recorded.add(a.acquisitionCost());
        }

        int leftOut = 0;
        for (LedgerRow r : ledger) {
            if ("CROP_CYCLE".equals(r.targetType())) { leftOut++; continue; }
            Acc a = acc(money, typeOf, idOf, r.targetType(), r.targetId());
            switch (r.category() == null ? "" : r.category()) {
                case "LABOUR" -> a.labour = a.labour.add(nz(r.amount()));
                case "EQUIPMENT" -> a.equipment = a.equipment.add(nz(r.amount()));
                case "FUEL" -> a.fuel = a.fuel.add(nz(r.amount()));
                default -> a.other = a.other.add(nz(r.amount()));      // OTHER_DIRECT and any category not known here: never dropped
            }
        }
        for (RevenueRow r : revenue) {
            if ("CROP_CYCLE".equals(r.targetType())) { leftOut++; continue; }
            Acc a = acc(money, typeOf, idOf, r.targetType(), r.targetId());
            a.revenue = a.revenue.add(nz(r.revenue()));
        }

        // an enterprise that money was aimed at belongs to itself
        for (Map.Entry<String, String> e : typeOf.entrySet())
            if ("ENTERPRISE".equals(e.getValue())) enterpriseOf.put(idOf.get(e.getKey()), idOf.get(e.getKey()));

        List<UnitProfit> units = new ArrayList<>();
        for (Map.Entry<String, Acc> e : money.entrySet()) {
            Acc a = e.getValue();
            units.add(new UnitProfit(typeOf.get(e.getKey()), idOf.get(e.getKey()), null, null, null, a.revenue, a.recorded, a.labour, a.equipment, a.fuel, a.other,
                    BigDecimal.ZERO, BigDecimal.ZERO, null, List.of()));
        }
        return new Result(units, enterpriseOf, leftOut);
    }

    private static void addRecorded(Map<String, Acc> money, Map<String, String> typeOf, Map<String, UUID> idOf, CostRow r) {
        boolean animal = r.animalId() != null;
        UUID id = animal ? r.animalId() : r.groupId();
        if (id == null) return;
        Acc a = acc(money, typeOf, idOf, animal ? "ANIMAL" : "GROUP", id);
        a.recorded = a.recorded.add(nz(r.amount()));
    }

    private static Acc acc(Map<String, Acc> money, Map<String, String> typeOf, Map<String, UUID> idOf, String type, UUID id) {
        String key = type + ":" + id;
        typeOf.putIfAbsent(key, type);
        idOf.putIfAbsent(key, id);
        return money.computeIfAbsent(key, k -> new Acc());
    }

    /** Kept so a caller can say which rules the categories follow. */
    public static List<String> categories() { return AgBudgetRules.CATEGORIES; }
}
