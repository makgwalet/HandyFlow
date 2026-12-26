package za.co.handyflow.platform.agriculture.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.CategoryRow;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.EnterpriseRow;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.Line;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.Result;
import za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.UnitProfit;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AgBudgetCompareTest {

    private static final UUID MAIZE = UUID.randomUUID(), SOYA = UUID.randomUUID();
    private static final UUID C1 = UUID.randomUUID(), C2 = UUID.randomUUID(), C3 = UUID.randomUUID(), C4 = UUID.randomUUID();

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static UnitProfit cycle(UUID id, String revenue, String recorded, String labour, String equipment, String fuel, String other) {
        return new UnitProfit("CROP_CYCLE", id, "cycle", "HARVESTED", "COMPLETE", d(revenue), d(recorded), d(labour), d(equipment), d(fuel), d(other),
                d("0"), d("0"), null, List.of());
    }

    private static CategoryRow cat(EnterpriseRow r, String category) {
        for (CategoryRow c : r.categories()) if (c.category().equals(category)) return c;
        throw new AssertionError("no category " + category);
    }

    private static EnterpriseRow of(Result r, UUID enterprise) {
        for (EnterpriseRow e : r.enterprises()) if ((e.enterpriseId() == null ? enterprise == null : e.enterpriseId().equals(enterprise))) return e;
        throw new AssertionError("no enterprise " + enterprise);
    }

    @Test
    @DisplayName("each crop cycle is counted once, under the enterprise of its cycle, and the whole season is the exact sum")
    void groupsByEnterprise() {
        Result r = AgBudgetCompare.compare(
                List.of(new Line(MAIZE, "FUEL", d("1000")), new Line(SOYA, "FUEL", d("500"))),
                Map.of(C1, MAIZE, C2, MAIZE, C3, SOYA),
                List.of(cycle(C1, "0", "0", "0", "0", "300", "0"), cycle(C2, "0", "0", "0", "0", "200", "0"), cycle(C3, "0", "0", "0", "0", "700", "0")));
        assertEquals(d("500.00"), cat(of(r, MAIZE), "FUEL").variance().actual());
        assertEquals("WITHIN", cat(of(r, MAIZE), "FUEL").variance().state());
        assertEquals(d("700.00"), cat(of(r, SOYA), "FUEL").variance().actual());
        assertEquals("OVER", cat(of(r, SOYA), "FUEL").variance().state());
        assertEquals(d("1200.00"), cat(r.total(), "FUEL").variance().actual());
        assertEquals(d("1500.00"), cat(r.total(), "FUEL").variance().budget());
    }

    @Test
    @DisplayName("a cycle with no enterprise is shown last under 'no enterprise' (null), and is not lost")
    void noEnterpriseLast() {
        Result r = AgBudgetCompare.compare(List.of(new Line(MAIZE, "LABOUR", d("10"))), Map.of(C1, MAIZE),
                List.of(cycle(C1, "0", "0", "5", "0", "0", "0"), cycle(C4, "0", "0", "7", "0", "0", "0")));
        assertEquals(2, r.enterprises().size());
        assertNull(r.enterprises().get(1).enterpriseId());
        assertEquals("NOT_BUDGETED", cat(r.enterprises().get(1), "LABOUR").variance().state());
        assertEquals(d("12.00"), cat(r.total(), "LABOUR").variance().actual());
    }

    @Test
    @DisplayName("an enterprise that has a budget but no money yet still appears, with nothing spent")
    void budgetOnlyEnterprise() {
        Result r = AgBudgetCompare.compare(List.of(new Line(SOYA, "REVENUE", d("9000"))), Map.of(), List.of());
        assertEquals(1, r.enterprises().size());
        assertEquals("BELOW_PLAN", cat(of(r, SOYA), "REVENUE").variance().state());
        assertEquals(d("0.00"), cat(of(r, SOYA), "REVENUE").variance().actual());
    }

    @Test
    @DisplayName("every category of the profitability row lands in its own category")
    void categoriesMap() {
        Result r = AgBudgetCompare.compare(List.of(), Map.of(C1, MAIZE), List.of(cycle(C1, "1000", "100", "200", "300", "400", "500")));
        EnterpriseRow e = of(r, MAIZE);
        assertEquals(d("1000.00"), cat(e, "REVENUE").variance().actual());
        assertEquals(d("100.00"), cat(e, "RECORDED_COSTS").variance().actual());
        assertEquals(d("200.00"), cat(e, "LABOUR").variance().actual());
        assertEquals(d("300.00"), cat(e, "EQUIPMENT").variance().actual());
        assertEquals(d("400.00"), cat(e, "FUEL").variance().actual());
        assertEquals(d("500.00"), cat(e, "OTHER_DIRECT").variance().actual());
    }

    @Test
    @DisplayName("cost totals leave revenue out; margin is revenue minus cost, for the budget and for the actual")
    void totalsAndMargin() {
        Result r = AgBudgetCompare.compare(
                List.of(new Line(MAIZE, "REVENUE", d("5000")), new Line(MAIZE, "LABOUR", d("1000")), new Line(MAIZE, "FUEL", d("500"))),
                Map.of(C1, MAIZE), List.of(cycle(C1, "4000", "0", "1200", "0", "300", "0")));
        EnterpriseRow e = of(r, MAIZE);
        assertEquals(d("1500.00"), e.budgetCost());
        assertEquals(d("1500.00"), e.actualCost());
        assertEquals(d("3500.00"), e.budgetMargin());
        assertEquals(d("2500.00"), e.actualMargin());
    }

    @Test
    @DisplayName("a row that is not a crop cycle is still counted, under no enterprise, and is reported")
    void otherRowsKept() {
        UnitProfit other = new UnitProfit("UNLISTED", null, "x", null, "IN_PROGRESS", d("0"), d("0"), d("9"), d("0"), d("0"), d("0"), d("0"), d("0"), null, List.of());
        Result r = AgBudgetCompare.compare(List.of(), Map.of(), List.of(other));
        assertEquals(1, r.unplacedUnits());
        assertEquals(d("9.00"), cat(r.total(), "LABOUR").variance().actual());
    }

    @Test
    @DisplayName("two lines for one enterprise and category are added together")
    void duplicateLinesAdd() {
        Result r = AgBudgetCompare.compare(List.of(new Line(MAIZE, "FUEL", d("100")), new Line(MAIZE, "FUEL", d("50"))), Map.of(), List.of());
        assertEquals(d("150.00"), cat(of(r, MAIZE), "FUEL").variance().budget());
    }
}
