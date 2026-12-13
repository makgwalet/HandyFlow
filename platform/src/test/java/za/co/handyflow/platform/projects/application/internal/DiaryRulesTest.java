package za.co.handyflow.platform.projects.application.internal;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
class DiaryRulesTest {
    @Test void delayNeedsACauseAndSaneHours() {
        assertNull(DiaryRules.delayProblem(null, null));
        assertNull(DiaryRules.delayProblem(BigDecimal.ZERO, null));
        assertNull(DiaryRules.delayProblem(new BigDecimal("4.5"), "weather"));
        assertNotNull(DiaryRules.delayProblem(new BigDecimal("4"), null));
        assertNotNull(DiaryRules.delayProblem(new BigDecimal("25"), "WEATHER"));
        assertNotNull(DiaryRules.delayProblem(new BigDecimal("-1"), "WEATHER"));
        assertNotNull(DiaryRules.delayProblem(null, "BAD"));
    }
    @Test void tradesAreReadOnePerLine() {
        assertEquals(2, DiaryRules.trades("Bricklayers: 6\nLabourers: 10\n").size());
        assertEquals(16, DiaryRules.tradeTotal("Bricklayers: 6\n\nLabourers: 10"));
        assertNull(DiaryRules.trades("Bricklayers six"));
        assertNull(DiaryRules.trades("Bricklayers: six"));
        assertNull(DiaryRules.tradeProblem("Bricklayers: 6"));
        assertNotNull(DiaryRules.tradeProblem("oops"));
        assertEquals(0, DiaryRules.trades("").size());
    }
    @Test void headcountWarningOnlyWhenTheyDiffer() {
        assertNull(DiaryRules.headcountWarning(16, "A: 6\nB: 10"));
        assertNotNull(DiaryRules.headcountWarning(12, "A: 6\nB: 10"));
        assertNull(DiaryRules.headcountWarning(12, ""));
    }
}
