package za.co.handyflow.platform.agriculture.application.internal;

import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules.Variance;
import za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.UnitProfit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Puts a budget next to what actually happened. Pure: it is given the budget lines, the unit (crop cycle, animal, group or enterprise) to enterprise map and the unit rows of the
 * farm's season Profitability report, so a budget actual is always the same number as the Profitability screen shows for the same units.
 * Each crop cycle row is counted once, under the enterprise of its cycle (or under "no enterprise"). The Profitability report's categories
 * map straight across: recorded costs, labour, equipment, fuel, other direct, and revenue.
 */
public final class AgBudgetCompare {

    private AgBudgetCompare() {}

    /** One budget line as stored. {@code enterpriseId} null means "no enterprise". */
    public record Line(UUID enterpriseId, String category, BigDecimal amount) {}

    public record CategoryRow(String category, Variance variance) {}

    /** One enterprise (or "no enterprise" when {@code enterpriseId} is null): a row per category and its totals. */
    public record EnterpriseRow(UUID enterpriseId, List<CategoryRow> categories, BigDecimal budgetCost, BigDecimal actualCost,
                                BigDecimal budgetMargin, BigDecimal actualMargin) {}

    public record Result(List<EnterpriseRow> enterprises, EnterpriseRow total, int unplacedUnits) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return v.setScale(2, java.math.RoundingMode.HALF_UP); }

    public static Result compare(List<Line> lines, Map<UUID, UUID> enterpriseOfUnit, List<UnitProfit> units) {
        // budget by (enterprise, category)
        Map<UUID, Map<String, BigDecimal>> budget = new LinkedHashMap<>();
        for (Line l : lines) budget.computeIfAbsent(l.enterpriseId(), k -> new HashMap<>()).merge(l.category(), nz(l.amount()), BigDecimal::add);

        // actual by (enterprise, category)
        Map<UUID, Map<String, BigDecimal>> actual = new LinkedHashMap<>();
        int unplaced = 0;
        for (UnitProfit u : units) {
            UUID enterprise = u.targetId() == null ? null : enterpriseOfUnit.get(u.targetId());
            // a row that is not a crop cycle and is not in the map still counts, under "no enterprise", so nothing is dropped
            if (!"CROP_CYCLE".equals(u.targetType()) && (u.targetId() == null || !enterpriseOfUnit.containsKey(u.targetId()))) unplaced++;
            Map<String, BigDecimal> m = actual.computeIfAbsent(enterprise, k -> new HashMap<>());
            m.merge(AgBudgetRules.REVENUE, nz(u.revenue()), BigDecimal::add);
            m.merge(AgBudgetRules.RECORDED_COSTS, nz(u.recordedCost()), BigDecimal::add);
            m.merge(AgBudgetRules.LABOUR, nz(u.labour()), BigDecimal::add);
            m.merge(AgBudgetRules.EQUIPMENT, nz(u.equipment()), BigDecimal::add);
            m.merge(AgBudgetRules.FUEL, nz(u.fuel()), BigDecimal::add);
            m.merge(AgBudgetRules.OTHER_DIRECT, nz(u.otherDirect()), BigDecimal::add);
        }

        // every enterprise that has either a budget line or money, "no enterprise" last
        List<UUID> keys = new ArrayList<>();
        for (UUID k : budget.keySet()) if (k != null && !keys.contains(k)) keys.add(k);
        for (UUID k : actual.keySet()) if (k != null && !keys.contains(k)) keys.add(k);
        boolean hasNone = budget.containsKey(null) || actual.containsKey(null);

        List<EnterpriseRow> rows = new ArrayList<>();
        Map<String, BigDecimal> totalBudget = new HashMap<>(), totalActual = new HashMap<>();
        List<UUID> order = new ArrayList<>(keys);
        if (hasNone) order.add(null);
        for (UUID e : order) {
            Map<String, BigDecimal> b = budget.getOrDefault(e, Map.of());
            Map<String, BigDecimal> a = actual.getOrDefault(e, Map.of());
            for (String c : AgBudgetRules.CATEGORIES) {
                if (b.containsKey(c)) totalBudget.merge(c, b.get(c), BigDecimal::add);
                if (a.containsKey(c)) totalActual.merge(c, a.get(c), BigDecimal::add);
            }
            rows.add(row(e, b, a));
        }
        return new Result(rows, row(null, totalBudget, totalActual), unplaced);
    }

    private static EnterpriseRow row(UUID enterprise, Map<String, BigDecimal> b, Map<String, BigDecimal> a) {
        List<CategoryRow> cats = new ArrayList<>();
        BigDecimal bc = BigDecimal.ZERO, ac = BigDecimal.ZERO;
        for (String c : AgBudgetRules.CATEGORIES) {
            Variance v = AgBudgetRules.compare(c, b.get(c), a.get(c));
            cats.add(new CategoryRow(c, v));
            if (AgBudgetRules.isCost(c)) { bc = bc.add(nz(v.budget())); ac = ac.add(v.actual()); }
        }
        BigDecimal budgetRev = b.getOrDefault(AgBudgetRules.REVENUE, BigDecimal.ZERO);
        BigDecimal actualRev = a.getOrDefault(AgBudgetRules.REVENUE, BigDecimal.ZERO);
        return new EnterpriseRow(enterprise, List.copyOf(cats), money(bc), money(ac), money(budgetRev.subtract(bc)), money(actualRev.subtract(ac)));
    }
}
