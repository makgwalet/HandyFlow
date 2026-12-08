package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AssuranceRules;
import za.co.handyflow.platform.internalaudit.application.internal.AssuranceRules.Provider;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AssuranceRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final UUID ID = UUID.randomUUID();
    private static Provider p(String line, LocalDate last, Integer every) { return AssuranceRules.provider(UUID.randomUUID(), line, "Who", "Reviews the process", last, every, null, TODAY); }

    @Test
    void anEntryIsChecked() {
        assertNull(AssuranceRules.problem("SECOND", "Risk team", "Quarterly review", TODAY.minusDays(5), 3, TODAY, 0));
        assertNull(AssuranceRules.problem("EXTERNAL", "Audit firm", "Annual audit", null, null, TODAY, 29));
        assertNotNull(AssuranceRules.problem("FOURTH", "Risk team", "Quarterly review", null, null, TODAY, 0));
        assertNotNull(AssuranceRules.problem(null, "Risk team", "Quarterly review", null, null, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "x", "Quarterly review", null, null, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "Team", "abc", null, null, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "Team", "Monthly check", TODAY.plusDays(1), null, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "Team", "Monthly check", null, 0, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "Team", "Monthly check", null, 61, TODAY, 0));
        assertNotNull(AssuranceRules.problem("FIRST", "Team", "Monthly check", null, null, TODAY, 30));
    }

    @Test
    void overdueNeedsADateAndAFrequency() {
        assertTrue(AssuranceRules.overdue(TODAY.minusMonths(7), 6, TODAY));
        assertFalse(AssuranceRules.overdue(TODAY.minusMonths(5), 6, TODAY));
        assertFalse(AssuranceRules.overdue(null, 6, TODAY));
        assertFalse(AssuranceRules.overdue(TODAY.minusYears(3), null, TODAY));
        assertTrue(p("FIRST", null, 6).undated());
    }

    @Test
    void nobodyListedIsFlagged() {
        var a = AssuranceRules.analyse(ID, "Payroll", "LOW", List.of());
        assertEquals(List.of("NO_ASSURANCE"), a.flags());
    }

    @Test
    void onlyManagementIsFlagged() {
        assertEquals(List.of("ONLY_FIRST_LINE"), AssuranceRules.analyse(ID, "x", "LOW", List.of(p("FIRST", null, null))).flags());
        assertTrue(AssuranceRules.analyse(ID, "x", "LOW", List.of(p("FIRST", null, null), p("SECOND", null, null))).flags().isEmpty());
    }

    @Test
    void highRiskNeedsAnIndependentProvider() {
        assertEquals(List.of("HIGH_RISK_NO_INDEPENDENT"), AssuranceRules.analyse(ID, "x", "HIGH", List.of(p("FIRST", null, null), p("SECOND", null, null))).flags());
        assertTrue(AssuranceRules.analyse(ID, "x", "HIGH", List.of(p("THIRD", null, null))).flags().isEmpty());
        assertTrue(AssuranceRules.analyse(ID, "x", "CRITICAL", List.of(p("EXTERNAL", null, null))).flags().isEmpty());
        assertEquals(List.of("NO_ASSURANCE", "HIGH_RISK_NO_INDEPENDENT"), AssuranceRules.analyse(ID, "x", "CRITICAL", List.of()).flags());
    }

    @Test
    void overdueActivityIsFlaggedAndLinesAreOrdered() {
        var a = AssuranceRules.analyse(ID, "x", "LOW", List.of(p("EXTERNAL", TODAY.minusMonths(30), 12), p("FIRST", null, null)));
        assertEquals(List.of("OVERDUE"), a.flags());
        assertEquals(List.of("FIRST", "EXTERNAL"), a.lines());
    }

    @Test
    void summaryCountsFlags() {
        var s = AssuranceRules.summarise(List.of(
                AssuranceRules.analyse(ID, "a", "HIGH", List.of()),
                AssuranceRules.analyse(ID, "b", "LOW", List.of(p("FIRST", TODAY.minusMonths(20), 12))),
                AssuranceRules.analyse(ID, "c", "LOW", List.of(p("THIRD", null, null)))));
        assertEquals(3, s.areas());
        assertEquals(1, s.noAssurance());
        assertEquals(1, s.firstLineOnly());
        assertEquals(1, s.overdue());
        assertEquals(1, s.highRiskWithoutIndependent());
    }
}
