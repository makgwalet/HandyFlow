package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Audit E6: reversing a receipt takes its price out of the tank's average cost. */
class FuelWacRulesTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static void near(String expected, BigDecimal actual) { assertTrue(bd(expected).subtract(actual).abs().compareTo(bd("0.001")) < 0, expected + " vs " + actual); }

    @Test @DisplayName("a mistyped price is taken back out: R220 a litre reversed leaves the R20 stock at R20")
    void typoRemoved() {
        near("20", FuelWacRules.unwind(bd("15000"), bd("86.6667"), bd("5000"), bd("220")));
    }

    @Test @DisplayName("a receipt at the same cost as the tank leaves the cost alone")
    void sameCost() {
        assertEquals(0, bd("22.5").compareTo(FuelWacRules.unwind(bd("20000"), bd("22.5"), bd("5000"), bd("22.5"))));
    }

    @Test @DisplayName("nothing left, or no cost recorded: unchanged")
    void edges() {
        assertEquals(bd("22"), FuelWacRules.unwind(bd("5000"), bd("22"), bd("5000"), bd("22")));
        assertNull(FuelWacRules.unwind(bd("100"), null, bd("10"), bd("5")));
    }

    @Test @DisplayName("a result below zero (later receipts moved the cost a long way) leaves the cost alone and says so")
    void cannotUnwind() {
        assertEquals(bd("1"), FuelWacRules.unwind(bd("100"), bd("1"), bd("50"), bd("10")));
        assertTrue(FuelWacRules.couldNotUnwind(bd("100"), bd("1"), bd("50"), bd("10")));
        assertFalse(FuelWacRules.couldNotUnwind(bd("15000"), bd("86.6667"), bd("5000"), bd("220")));
    }

    @Test @DisplayName("on the tank: receive at a wrong price, reverse it, and the cost and level are back")
    void onTheTank() {
        FuelTank t = FuelTank.create(TenantId.of(UUID.randomUUID()), "D1", "DIESEL", bd("30000"), "Yard", bd("20"));
        t.addStock(bd("10000"), bd("20"));
        t.addStock(bd("5000"), bd("220")); // the typo
        assertTrue(t.getCostPerLitreWac().compareTo(bd("80")) > 0);
        t.removeReceiptStock(bd("5000"), bd("220"));
        near("20", t.getCostPerLitreWac());
        assertEquals(0, bd("10000").compareTo(t.getCurrentLitres()));
    }
}
