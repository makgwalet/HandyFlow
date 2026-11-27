package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DesignRulesTest {
    @Test void defaultsAreValid() {
        DesignRules.Design d = DesignRules.defaults();
        assertNull(DesignRules.problem(d.accent(), d.paper(), d.fontSize(), d.footer()));
        assertTrue(d.employerContributions());
        assertFalse(d.bankDetails());
    }
    @Test void accentMustBeHex() {
        assertNotNull(DesignRules.problem("red", "A4", "NORMAL", null));
        assertNotNull(DesignRules.problem("#12345", "A4", "NORMAL", null));
        assertNotNull(DesignRules.problem(null, "A4", "NORMAL", null));
        assertNull(DesignRules.problem("#aa0000", "A4", "NORMAL", null));
    }
    @Test void lightAccentIsRefused() {
        assertNotNull(DesignRules.problem("#FFFF00", "A4", "NORMAL", null));
        assertNotNull(DesignRules.problem("#CCCCCC", "A4", "NORMAL", null));
        assertNull(DesignRules.problem("#000000", "A4", "NORMAL", null));
    }
    @Test void contrastOfBlackAndWhite() {
        assertTrue(DesignRules.contrastWithWhite("#000000") > 20);
        assertTrue(DesignRules.contrastWithWhite("#FFFFFF") < 1.1);
    }
    @Test void paperAndFontSize() {
        assertNull(DesignRules.problem("#000000", "A5", "LARGE", null));
        assertNotNull(DesignRules.problem("#000000", "Letter", "NORMAL", null));
        assertNotNull(DesignRules.problem("#000000", "A4", "HUGE", null));
    }
    @Test void footer() {
        assertNull(DesignRules.problem("#000000", "A4", "NORMAL", "Questions? Call 011 555 0100"));
        assertNotNull(DesignRules.problem("#000000", "A4", "NORMAL", "x".repeat(201)));
        assertNotNull(DesignRules.problem("#000000", "A4", "NORMAL", "line one\nline two"));
        assertNull(DesignRules.cleanFooter("   "));
        assertEquals("Hello", DesignRules.cleanFooter("  Hello "));
    }
    @Test void accountMask() {
        assertEquals("****6789", DesignRules.maskAccount("1234 5678 9"  .replace("9", "") + "6789"));
        assertEquals("****", DesignRules.maskAccount("123"));
        assertNull(DesignRules.maskAccount(null));
        assertNull(DesignRules.maskAccount("  "));
        assertEquals("****4321", DesignRules.maskAccount("62001234321"));
    }
    @Test void sizes() { assertEquals(10f, DesignRules.baseSize("NORMAL")); assertEquals(12f, DesignRules.baseSize("LARGE")); }
}
