package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class BkBalanceRulesTest {
    @Test void deletingMoneyInTakesItBackOff() { assertEquals(new BigDecimal("-250.00"), BkBalanceRules.shiftOnDelete("CREDIT", new BigDecimal("250.00"))); }
    @Test void deletingMoneyOutPutsItBack() { assertEquals(new BigDecimal("80.50"), BkBalanceRules.shiftOnDelete("DEBIT", new BigDecimal("80.50"))); }
    @Test void aRunningBalanceStaysConsistent() {
        // 1000 +250 in = 1250, -80.50 out = 1169.50. Delete the 250 line: account 919.50, later line 919.50.
        BigDecimal shift = BkBalanceRules.shiftOnDelete("CREDIT", new BigDecimal("250.00"));
        assertEquals(new BigDecimal("919.50"), new BigDecimal("1169.50").add(shift));
    }
}
