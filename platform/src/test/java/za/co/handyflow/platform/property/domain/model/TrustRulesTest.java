package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TrustRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void itemsNet() {
        BigDecimal n = TrustRules.itemsNet(List.of(new TrustRules.Item("DEPOSIT_IN_TRANSIT", d("5000")), new TrustRules.Item("UNPRESENTED_PAYMENT", d("12000.50")), new TrustRules.Item("OTHER_ADD", d("100")), new TrustRules.Item("OTHER_LESS", d("50"))));
        assertEquals(d("-6950.50"), n);
    }
    @Test void adjustedAndDifference() {
        BigDecimal adj = TrustRules.adjustedBank(d("100000"), d("-6950.50"));
        assertEquals(d("93049.50"), adj);
        assertEquals(d("0.00"), TrustRules.difference(adj, d("93049.50")));
        assertEquals(d("-500.00"), TrustRules.difference(adj, d("93549.50")));
        assertTrue(TrustRules.shortfall(d("-500.00")));
        assertFalse(TrustRules.shortfall(d("20.00")));
    }
    @Test void signOffNeedsExplanationForDifference() {
        assertNull(TrustRules.signOffProblem(d("0.00"), null));
        assertNotNull(TrustRules.signOffProblem(d("-20.00"), null));
        assertNotNull(TrustRules.signOffProblem(d("-20.00"), "short"));
        assertNull(TrustRules.signOffProblem(d("-20.00"), "Bank charge not yet journalled"));
    }
    @Test void mandateStates() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        assertEquals("ACTIVE", TrustRules.mandateState(LocalDate.of(2026, 1, 1), null, 60, today));
        assertEquals("ACTIVE", TrustRules.mandateState(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 6, 1), 60, today));
        assertEquals("EXPIRING", TrustRules.mandateState(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 31), 60, today));
        assertEquals("EXPIRED", TrustRules.mandateState(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 11, 30), 60, today));
        assertEquals("NOT_STARTED", TrustRules.mandateState(LocalDate.of(2027, 1, 1), null, 60, today));
    }
    @Test void overlaps() {
        assertTrue(TrustRules.overlaps(LocalDate.of(2026, 1, 1), null, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));
        assertFalse(TrustRules.overlaps(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1), null));
        assertTrue(TrustRules.overlaps(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31), null));
    }
}
