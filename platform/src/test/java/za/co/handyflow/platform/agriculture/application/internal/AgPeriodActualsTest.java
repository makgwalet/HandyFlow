package za.co.handyflow.platform.agriculture.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.CategoryRow;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.EnterpriseRow;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.AnimalIn;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.CostRow;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.GroupIn;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.Result;
import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.LedgerRow;
import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.RevenueRow;
import za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.UnitProfit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AgPeriodActualsTest {

    private static final LocalDate FROM = LocalDate.of(2027, 3, 1), TO = LocalDate.of(2028, 2, 28);
    private static final UUID BEEF = UUID.randomUUID(), A1 = UUID.randomUUID(), A2 = UUID.randomUUID(), G1 = UUID.randomUUID(), CYCLE = UUID.randomUUID();

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static UnitProfit unit(Result r, String type, UUID id) {
        for (UnitProfit u : r.units()) if (u.targetType().equals(type) && id.equals(u.targetId())) return u;
        return null;
    }

    private static Result build(List<AnimalIn> animals, List<GroupIn> groups, List<CostRow> feed, List<CostRow> health, List<LedgerRow> ledger, List<RevenueRow> revenue) {
        return AgPeriodActuals.build(FROM, TO, animals, groups, feed, health, ledger, revenue);
    }

    @Test
    @DisplayName("feed and health of an animal and of a group are recorded costs of that animal or group")
    void feedAndHealth() {
        Result r = build(List.of(new AnimalIn(A1, BEEF, false, null, null)), List.of(new GroupIn(G1, BEEF)),
                List.of(new CostRow(A1, null, d("100")), new CostRow(null, G1, d("40"))), List.of(new CostRow(A1, null, d("25.50"))), List.of(), List.of());
        assertEquals(d("125.50"), unit(r, "ANIMAL", A1).recordedCost());
        assertEquals(d("40"), unit(r, "GROUP", G1).recordedCost());
        assertEquals(BEEF, r.enterpriseOf().get(A1));
        assertEquals(BEEF, r.enterpriseOf().get(G1));
    }

    @Test
    @DisplayName("a purchase price counts only when the animal was bought inside the range; breeding stock is capital and never counts")
    void purchases() {
        Result r = build(List.of(
                new AnimalIn(A1, BEEF, false, LocalDate.of(2027, 5, 1), d("9000")),     // bought in range
                new AnimalIn(A2, BEEF, false, LocalDate.of(2027, 2, 28), d("7000")),    // the day before the range
                new AnimalIn(UUID.randomUUID(), BEEF, true, LocalDate.of(2027, 6, 1), d("50000"))),  // breeding stock
                List.of(), List.of(), List.of(), List.of(), List.of());
        assertEquals(d("9000"), unit(r, "ANIMAL", A1).recordedCost());
        assertNull(unit(r, "ANIMAL", A2));
        assertEquals(1, r.units().size());
    }

    @Test
    @DisplayName("the first and last day of the range are inside it")
    void edges() {
        Result r = build(List.of(new AnimalIn(A1, null, false, FROM, d("1")), new AnimalIn(A2, null, false, TO, d("2")),
                new AnimalIn(UUID.randomUUID(), null, false, TO.plusDays(1), d("4"))), List.of(), List.of(), List.of(), List.of(), List.of());
        assertEquals(2, r.units().size());
    }

    @Test
    @DisplayName("ledger rows go to their category; unknown categories are not dropped; crop cycle rows are left out and counted")
    void ledger() {
        Result r = build(List.of(), List.of(), List.of(), List.of(), List.of(
                new LedgerRow("ANIMAL", A1, "LABOUR", d("10")), new LedgerRow("ANIMAL", A1, "EQUIPMENT", d("20")),
                new LedgerRow("ANIMAL", A1, "FUEL", d("30")), new LedgerRow("ANIMAL", A1, "OTHER_DIRECT", d("40")),
                new LedgerRow("ANIMAL", A1, "MYSTERY", d("5")), new LedgerRow("CROP_CYCLE", CYCLE, "FUEL", d("999"))), List.of());
        UnitProfit u = unit(r, "ANIMAL", A1);
        assertEquals(d("10"), u.labour());
        assertEquals(d("20"), u.equipment());
        assertEquals(d("30"), u.fuel());
        assertEquals(d("45"), u.otherDirect());
        assertNull(unit(r, "CROP_CYCLE", CYCLE));
        assertEquals(1, r.leftOutCropRows());
    }

    @Test
    @DisplayName("revenue goes to its target; crop cycle revenue is left out; money aimed at an enterprise belongs to that enterprise")
    void revenueAndEnterprise() {
        Result r = build(List.of(), List.of(), List.of(), List.of(), List.of(new LedgerRow("ENTERPRISE", BEEF, "FUEL", d("7"))),
                List.of(new RevenueRow("ANIMAL", A1, d("1500")), new RevenueRow("CROP_CYCLE", CYCLE, d("800")), new RevenueRow("ENTERPRISE", BEEF, d("100"))));
        assertEquals(d("1500"), unit(r, "ANIMAL", A1).revenue());
        assertEquals(d("100"), unit(r, "ENTERPRISE", BEEF).revenue());
        assertEquals(d("7"), unit(r, "ENTERPRISE", BEEF).fuel());
        assertEquals(BEEF, r.enterpriseOf().get(BEEF));
        assertEquals(1, r.leftOutCropRows());
    }

    @Test
    @DisplayName("a feed row with neither id is ignored, and nothing changes when there is no money")
    void emptyAndOdd() {
        assertEquals(0, build(List.of(), List.of(), List.of(new CostRow(null, null, d("5"))), List.of(), List.of(), List.of()).units().size());
        assertEquals(0, build(List.of(), List.of(), List.of(), List.of(), List.of(), List.of()).units().size());
    }

    @Test
    @DisplayName("through the budget comparison: each animal's money lands under its enterprise, and an animal with no enterprise under 'no enterprise'")
    void throughCompare() {
        Result r = build(List.of(new AnimalIn(A1, BEEF, false, null, null), new AnimalIn(A2, null, false, null, null)), List.of(),
                List.of(new CostRow(A1, null, d("300")), new CostRow(A2, null, d("50"))), List.of(), List.of(), List.of(new RevenueRow("ANIMAL", A1, d("1000"))));
        AgBudgetCompare.Result c = AgBudgetCompare.compare(
                List.of(new AgBudgetCompare.Line(BEEF, "RECORDED_COSTS", d("250"))), r.enterpriseOf(), r.units());
        EnterpriseRow beef = c.enterprises().get(0);
        assertEquals(BEEF, beef.enterpriseId());
        CategoryRow recorded = beef.categories().get(1);
        assertEquals("RECORDED_COSTS", recorded.category());
        assertEquals(d("300.00"), recorded.variance().actual());
        assertEquals("OVER", recorded.variance().state());
        assertNull(c.enterprises().get(1).enterpriseId());
        assertEquals(d("50.00"), c.enterprises().get(1).categories().get(1).variance().actual());
        assertEquals(0, c.unplacedUnits());
    }
}
