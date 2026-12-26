package za.co.handyflow.platform.agriculture.domain.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules.Action;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules.Variance;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class AgBudgetRulesTest {

    private static boolean allowed(String status, Action a) {
        try { AgBudgetRules.require(status, a); return true; } catch (IllegalStateException e) { return false; }
    }

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test
    @DisplayName("only a draft can have its lines written, be approved or be deleted; only an approved budget can be revised")
    void stateMoves() {
        for (Action a : new Action[] {Action.EDIT_LINES, Action.APPROVE, Action.DELETE}) {
            assertTrue(allowed("DRAFT", a), "draft " + a);
            assertFalse(allowed("APPROVED", a), "approved " + a);
            assertFalse(allowed("SUPERSEDED", a), "superseded " + a);
        }
        assertTrue(allowed("APPROVED", Action.REVISE));
        assertFalse(allowed("DRAFT", Action.REVISE));
        assertFalse(allowed("SUPERSEDED", Action.REVISE));
        assertFalse(allowed(null, Action.EDIT_LINES));
    }

    @Test
    @DisplayName("an approved budget says why it is locked")
    void lockedMessage() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> AgBudgetRules.require("APPROVED", Action.EDIT_LINES));
        assertTrue(e.getMessage().contains("Revise"));
    }

    @Test
    @DisplayName("categories: the six known ones, case and spaces forgiven, anything else refused; only revenue is not a cost")
    void categories() {
        assertEquals(6, AgBudgetRules.CATEGORIES.size());
        assertEquals("LABOUR", AgBudgetRules.category(" labour "));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.category("PROFIT"));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.category(null));
        assertFalse(AgBudgetRules.isCost("REVENUE"));
        for (String c : AgBudgetRules.CATEGORIES) if (!c.equals("REVENUE")) assertTrue(AgBudgetRules.isCost(c), c);
    }

    @Test
    @DisplayName("amounts: two decimals, zero allowed, never negative, never absurdly large")
    void amounts() {
        assertEquals(d("12.35"), AgBudgetRules.amount(d("12.345")));
        assertEquals(d("0.00"), AgBudgetRules.amount(d("0")));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.amount(d("-0.01")));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.amount(null));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.amount(d("1000000000000")));
        assertEquals(d("0.00"), AgBudgetRules.amount(d("-0.004")));   // rounds to zero first, so it is not "negative"
    }

    @Test
    @DisplayName("name and notes: a name is required and limited; notes may be empty and are limited")
    void nameAndNotes() {
        assertEquals("Maize 2027", AgBudgetRules.name("  Maize 2027 "));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.name(" "));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.name("x".repeat(201)));
        assertNull(AgBudgetRules.notes("  "));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.notes("x".repeat(1001)));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.requireLineCount(401));
        AgBudgetRules.requireLineCount(400);
    }

    @Test
    @DisplayName("a cost is OVER only when it is above the budget; at the budget it is WITHIN")
    void costStates() {
        assertEquals("OVER", AgBudgetRules.compare("FUEL", d("100"), d("100.01")).state());
        assertEquals("WITHIN", AgBudgetRules.compare("FUEL", d("100"), d("100")).state());
        assertEquals("WITHIN", AgBudgetRules.compare("FUEL", d("100"), d("40")).state());
    }

    @Test
    @DisplayName("revenue is BELOW_PLAN only when under the plan; a plan of zero is reached by any revenue")
    void revenueStates() {
        assertEquals("BELOW_PLAN", AgBudgetRules.compare("REVENUE", d("500"), d("499.99")).state());
        assertEquals("WITHIN", AgBudgetRules.compare("REVENUE", d("500"), d("500")).state());
        assertEquals("WITHIN", AgBudgetRules.compare("REVENUE", d("0"), d("10")).state());
    }

    @Test
    @DisplayName("money where no line was written is NOT_BUDGETED; no line and no money is NOTHING")
    void noLine() {
        assertEquals("NOT_BUDGETED", AgBudgetRules.compare("LABOUR", null, d("5")).state());
        assertEquals("NOT_BUDGETED", AgBudgetRules.compare("REVENUE", null, d("5")).state());
        assertEquals("NOTHING", AgBudgetRules.compare("LABOUR", null, null).state());
        // a line of zero is a budget ("plan to spend nothing"): spending anything is OVER
        assertEquals("OVER", AgBudgetRules.compare("LABOUR", d("0"), d("1")).state());
    }

    @Test
    @DisplayName("the difference is actual minus budget, the percent is actual over budget to one decimal, and null when the budget is zero or missing")
    void numbers() {
        Variance v = AgBudgetRules.compare("OTHER_DIRECT", d("300"), d("100"));
        assertEquals(d("-200.00"), v.difference());
        assertEquals(d("33.3"), v.percent());
        assertNull(AgBudgetRules.compare("OTHER_DIRECT", d("0"), d("100")).percent());
        assertNull(AgBudgetRules.compare("OTHER_DIRECT", null, d("100")).percent());
        assertEquals(d("100.00"), AgBudgetRules.compare("OTHER_DIRECT", null, d("100")).difference());
    }

    @Test
    @DisplayName("a budget is for a season or for a date range, never both and never neither; a range runs forward and is at most two years")
    void kinds() {
        java.time.LocalDate a = java.time.LocalDate.of(2027, 3, 1);
        assertEquals("SEASON", AgBudgetRules.kindOf("s", null, null));
        assertEquals("PERIOD", AgBudgetRules.kindOf(null, a, a));
        assertEquals("PERIOD", AgBudgetRules.kindOf(null, a, a.plusDays(730)));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf(null, a, a.plusDays(731)));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf(null, a, a.minusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf("s", a, a));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf("s", a, null));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf(null, a, null));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetRules.kindOf(null, null, null));
    }
}
