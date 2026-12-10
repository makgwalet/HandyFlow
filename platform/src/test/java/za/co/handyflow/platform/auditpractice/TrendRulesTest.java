package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.TrendRules;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TrendRulesTest {

    @Test
    void monthsEndWithTheCurrentOneOldestFirstAcrossYearEnd() {
        List<String> m = TrendRules.months(LocalDate.of(2026, 2, 15), 4);
        assertEquals(List.of("2025-11", "2025-12", "2026-01", "2026-02"), m);
        assertEquals(LocalDate.of(2025, 11, 1), TrendRules.from(LocalDate.of(2026, 2, 15), 4));
        assertEquals(1, TrendRules.months(LocalDate.of(2026, 2, 15), 1).size());
    }

    @Test
    void clampKeepsMonthsInRange() {
        assertEquals(12, TrendRules.clamp(null));
        assertEquals(1, TrendRules.clamp(0));
        assertEquals(1, TrendRules.clamp(-5));
        assertEquals(36, TrendRules.clamp(500));
        assertEquals(6, TrendRules.clamp(6));
    }

    @Test
    void fillGivesZeroWhereNothingWasRecorded() {
        List<String> m = List.of("2026-01", "2026-02", "2026-03");
        assertEquals(List.of(0, 4, 1), TrendRules.fill(m, Map.of("2026-02", 4, "2026-03", 1, "2025-12", 9)));
    }
}
