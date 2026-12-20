package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class PayablesRulesTest {
    @Test void billNumber() {
        assertEquals("INS-P-1-2027-01-15", PayablesRules.billNumber(" P 1 ", LocalDate.of(2027, 1, 15)));
        assertTrue(PayablesRules.billNumber("x".repeat(200), LocalDate.of(2027, 1, 15)).length() <= 80);
    }
    @Test void description() {
        assertEquals("Insurance premium P1 (Santam) due 2027-01-15", PayablesRules.description("P1", " Santam ", LocalDate.of(2027, 1, 15)));
        assertEquals("Insurance premium P1 due 2027-01-15", PayablesRules.description("P1", null, LocalDate.of(2027, 1, 15)));
    }
    @Test void problems() {
        assertNull(PayablesRules.problem("DUE", false, null));
        assertNotNull(PayablesRules.problem("DUE", true, null));
        assertNotNull(PayablesRules.problem("PAID", false, null));
        assertNotNull(PayablesRules.problem("DUE", false, "POSTED"));
    }
    @Test void labels() {
        assertEquals("Paid", PayablesRules.statusLabel("PAID"));
        assertEquals("Not found", PayablesRules.statusLabel(null));
        assertEquals("WEIRD", PayablesRules.statusLabel("WEIRD"));
    }
}
