package za.co.handyflow.platform.projects.application.internal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MoneyTextRulesTest {
    @Test void hidesRandAmountsInDifferentWritings() {
        assertEquals("Over budget by [amount hidden] on steel", MoneyTextRules.mask("Over budget by R 250 000 on steel"));
        assertEquals("Paid [amount hidden]", MoneyTextRules.mask("Paid R12,500.00"));
        assertEquals("Worth [amount hidden] now", MoneyTextRules.mask("Worth R1.2m now"));
        assertEquals("Cost [amount hidden] extra", MoneyTextRules.mask("Cost 5000 rand extra"));
        assertEquals("Total [amount hidden]", MoneyTextRules.mask("Total ZAR 99 000"));
    }
    @Test void leavesPlainNumbersAndWordsAlone() {
        assertEquals("3 days late, 12 people, Room R2 and Rebar R12", MoneyTextRules.mask("3 days late, 12 people, Room R2 and Rebar R12"));
        assertEquals("Delayed 5 days", MoneyTextRules.mask("Delayed 5 days"));
        assertNull(MoneyTextRules.mask(null));
    }
}
