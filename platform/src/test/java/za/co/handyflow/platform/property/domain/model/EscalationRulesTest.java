package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class EscalationRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private final LocalDate start = LocalDate.of(2025, 3, 15);
    private final List<RentEngine.Term> opening = List.of(new RentEngine.Term(start, d("10000.00")));

    @Test void steppedUsesEachYearsRate() {
        var due = RentEngine.escalationsDue(start, EscalationRules.stepped(Map.of(1, d("5"), 2, d("8"))), opening, LocalDate.of(2027, 6, 1));
        assertEquals(2, due.size());
        assertEquals(d("10500.00"), due.get(0).newRent());
        assertEquals(d("11340.00"), due.get(1).newRent());
    }
    @Test void steppedYearWithoutStepIsNoIncrease() {
        var due = RentEngine.escalationsDue(start, EscalationRules.stepped(Map.of(2, d("10"))), opening, LocalDate.of(2027, 6, 1));
        assertEquals(1, due.size());
        assertEquals(d("11000.00"), due.get(0).newRent());
    }
    @Test void cpiWaitsWhenNoFigureAndStopsLaterYears() {
        var due = RentEngine.escalationsDue(start, EscalationRules.cpi(Map.of(2027, d("5")), d("0"), null), opening, LocalDate.of(2027, 6, 1));
        assertEquals(0, due.size());   // year 1 (2026) has no figure, so year 2 must not jump ahead
    }
    @Test void cpiAddsMarginAndRespectsCap() {
        var due = RentEngine.escalationsDue(start, EscalationRules.cpi(Map.of(2026, d("6")), d("1"), d("6.5")), opening, LocalDate.of(2026, 6, 1));
        assertEquals(1, due.size());
        assertEquals(d("10650.00"), due.get(0).newRent());   // 6 + 1 = 7, capped at 6.5
    }
    @Test void fixedMatchesTheOldBehaviour() {
        var a = RentEngine.escalationsDue(start, d("8.5"), opening, LocalDate.of(2026, 3, 1));
        var b = RentEngine.escalationsDue(start, EscalationRules.fixed(d("8.5")), opening, LocalDate.of(2026, 3, 1));
        assertEquals(a.get(0).newRent(), b.get(0).newRent());
    }
    @Test void planProblems() {
        assertNotNull(EscalationRules.problem("WEIRD", Map.of(), null, null));
        assertNotNull(EscalationRules.problem("STEPPED", Map.of(), null, null));
        assertNotNull(EscalationRules.problem("STEPPED", Map.of(61, d("5")), null, null));
        assertNotNull(EscalationRules.problem("CPI", Map.of(), d("0"), null));
        assertNull(EscalationRules.problem("CPI", Map.of(), d("8"), d("1")));
        assertNull(EscalationRules.problem("FIXED", Map.of(), null, null));
    }
}
