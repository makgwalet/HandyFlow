package za.co.handyflow.platform.fuel.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Audit E8: a tank's type and capacity cannot be edited into an impossible state. */
class FuelTankEditGuardTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private FuelTank tank(String type, String capacity, String level) {
        FuelTank t = FuelTank.create(TenantId.of(UUID.randomUUID()), "D1", type, bd(capacity), "Yard", bd("20"));
        if (!"0".equals(level)) t.addStock(bd(level), bd("20"));
        return t;
    }

    @Test @DisplayName("a tank holding fuel cannot change fuel type")
    void typeChangeBlocked() {
        FuelTank t = tank("DIESEL", "30000", "20000");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> t.update("D1", "PETROL", bd("30000"), "Yard", bd("20")));
        assertTrue(e.getMessage().contains("20000"));
        assertEquals("DIESEL", t.getFuelType());
    }

    @Test @DisplayName("an empty tank can change type")
    void emptyCanChange() {
        FuelTank t = tank("DIESEL", "30000", "0");
        assertDoesNotThrow(() -> t.update("D1", "petrol", bd("30000"), "Yard", bd("20")));
        assertEquals("PETROL", t.getFuelType());
    }

    @Test @DisplayName("the same type in another letter case is not a change")
    void sameTypeCase() {
        FuelTank t = tank("DIESEL", "30000", "20000");
        assertDoesNotThrow(() -> t.update("Renamed", "diesel", bd("30000"), "Gate", bd("15")));
        assertEquals("Renamed", t.getName());
    }

    @Test @DisplayName("capacity cannot go below the current level, but can equal it")
    void capacityFloor() {
        FuelTank t = tank("DIESEL", "30000", "20000");
        assertThrows(IllegalArgumentException.class, () -> t.update("D1", "DIESEL", bd("19999"), "Yard", bd("20")));
        assertEquals(0, bd("30000").compareTo(t.getCapacityLitres()));
        assertDoesNotThrow(() -> t.update("D1", "DIESEL", bd("20000"), "Yard", bd("20")));
    }
}
