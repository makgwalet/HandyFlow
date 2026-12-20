package za.co.handyflow.platform.fuel;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Audit E5: own-tank fuel reaches a vehicle's cost per km at what it cost the company. */
class FuelFillupCostingTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test @DisplayName("own-use fuel (no selling price) is costed at the tank's average cost")
    void wacWhenNoPrice() {
        assertEquals(bd("21.4500"), FuelFillupCosting.unitCost(bd("21.4500"), null));
        assertEquals(bd("1072.50"), FuelFillupCosting.totalCost(bd("50"), bd("21.4500")));
    }

    @Test @DisplayName("the average cost wins over a selling price: the fleet pays what the fuel cost, not what it could be sold for")
    void wacWins() {
        assertEquals(bd("21.4500"), FuelFillupCosting.unitCost(bd("21.4500"), bd("25.00")));
    }

    @Test @DisplayName("falls back to the selling price when the tank has no cost, and to nothing when neither is known")
    void fallbacks() {
        assertEquals(bd("25.00"), FuelFillupCosting.unitCost(null, bd("25.00")));
        assertEquals(bd("25.00"), FuelFillupCosting.unitCost(BigDecimal.ZERO, bd("25.00")));
        assertNull(FuelFillupCosting.unitCost(null, null));
        assertNull(FuelFillupCosting.totalCost(bd("50"), null));
    }

    @Test @DisplayName("rounds the total to the cent")
    void rounding() {
        assertEquals(bd("333.33"), FuelFillupCosting.totalCost(bd("15.5"), bd("21.5053")));
    }

    @Test @DisplayName("the dispatch event carries the cost snapshot; the old seven-argument factory still works without it")
    void event() {
        UUID d = UUID.randomUUID(), v = UUID.randomUUID();
        TenantId t = TenantId.of(UUID.randomUUID());
        var withCost = FuelDispatchedToVehicleEvent.of(t, d, v, bd("40"), null, Instant.now(), 1000, bd("21.45"));
        assertEquals(bd("21.45"), withCost.costPerLitreAtSale());
        assertNull(FuelDispatchedToVehicleEvent.of(t, d, v, bd("40"), null, Instant.now(), 1000).costPerLitreAtSale());
        var rev = FuelDispatchReversedEvent.of(t, d, v);
        assertEquals(d, rev.dispatchId());
        assertEquals(v, rev.vehicleId());
    }
}
