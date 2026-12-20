package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class UtilityRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void consumptionIsTheDifference() {
        assertEquals(d("125.500"), UtilityRules.consumption(d("1000"), d("1125.5")));
        assertEquals(d("0.000"), UtilityRules.consumption(d("50"), d("50")));
    }
    @Test void aLowerReadingIsRefused() {
        assertNull(UtilityRules.consumption(d("1000"), d("999.9")));
        assertNull(UtilityRules.consumption(null, d("5")));
    }
    @Test void amountIsRateTimesUseRoundedPlusBasic() {
        assertEquals(d("358.44"), UtilityRules.amount(d("125.5"), d("2.8561"), d("0")));   // 358.44055 -> 358.44
        assertEquals(d("408.44"), UtilityRules.amount(d("125.5"), d("2.8561"), d("50")));
    }
    @Test void sharesAddUpToTheBillToTheCent() {
        List<BigDecimal> s = UtilityRules.apportion(d("1000.00"), List.of(d("1"), d("1"), d("1")));
        assertEquals(d("1000.00"), s.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(d("333.34"), s.get(0));   // the left-over cent goes to the first of the equal shares
        assertEquals(d("333.33"), s.get(1));
        assertEquals(d("333.33"), s.get(2));
    }
    @Test void largerUseCarriesMoreOfTheBill() {
        List<BigDecimal> s = UtilityRules.apportion(d("900.00"), List.of(d("10"), d("20"), d("30")));
        assertEquals(d("150.00"), s.get(0));
        assertEquals(d("300.00"), s.get(1));
        assertEquals(d("450.00"), s.get(2));
    }
    @Test void allZeroUseSharesEqually() {
        List<BigDecimal> s = UtilityRules.apportion(d("100.00"), List.of(d("0"), d("0")));
        assertEquals(d("50.00"), s.get(0));
        assertEquals(d("50.00"), s.get(1));
    }
    @Test void oddCentsStillBalance() {
        List<BigDecimal> s = UtilityRules.apportion(d("100.01"), List.of(d("3"), d("5"), d("7")));
        assertEquals(d("100.01"), s.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    @Test void noUnitsGivesNothing() {
        assertEquals(0, UtilityRules.apportion(d("10"), List.of()).size());
    }
}
