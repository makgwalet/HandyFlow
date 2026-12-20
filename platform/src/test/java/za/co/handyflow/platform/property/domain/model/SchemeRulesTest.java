package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SchemeRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void quotasMustAddTo100() {
        assertNull(SchemeRules.quotaProblem(List.of(d("33.3333"), d("33.3333"), d("33.3334"))));
        assertNotNull(SchemeRules.quotaProblem(List.of(d("50"), d("40"))));
        assertNotNull(SchemeRules.quotaProblem(List.of(d("60"), d("50"))));
        assertNotNull(SchemeRules.quotaProblem(List.of()));
    }
    @Test void yearAddsUpExactly() {
        BigDecimal annual = d("100000.00");
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = 1; m <= 12; m++) sum = sum.add(SchemeRules.monthAmount(annual, m));
        assertEquals(annual, sum);
        assertEquals(d("8333.33"), SchemeRules.monthAmount(annual, 1));
        assertEquals(d("8333.37"), SchemeRules.monthAmount(annual, 12));
    }
    @Test void balanceAndArrears() {
        assertEquals(d("2500.00"), SchemeRules.balance(d("10000"), d("7500")));
        assertEquals(d("-100.00"), SchemeRules.balance(d("1000"), d("1100")));
        assertEquals(2, SchemeRules.monthsInArrears(d("1500"), d("1000")));
        assertEquals(0, SchemeRules.monthsInArrears(d("-5"), d("1000")));
        assertEquals(0, SchemeRules.monthsInArrears(d("500"), d("0")));
    }
    @Test void specialLevyNeedsReason() {
        assertNotNull(SchemeRules.specialProblem(d("0"), "Roof repairs approved at the AGM"));
        assertNotNull(SchemeRules.specialProblem(d("1000"), "roof"));
        assertNull(SchemeRules.specialProblem(d("1000"), "Roof repairs approved at the AGM"));
    }
}
