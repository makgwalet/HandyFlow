package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Due;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Profile;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Dates checked against the SARS calendar and the VAT Act s27 categories. */
class DeadlineRulesTest {

    // 2026 SA public holidays that matter here
    private static final Set<LocalDate> HOL = Set.of(
            LocalDate.of(2026, 4, 3), LocalDate.of(2026, 4, 27), LocalDate.of(2026, 5, 1),
            LocalDate.of(2026, 6, 16), LocalDate.of(2026, 8, 10), LocalDate.of(2026, 9, 24),
            LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26));

    private static List<Due> gen(Profile p, int year) { return DeadlineRules.forClient(p, year, HOL::contains); }

    private static Due find(List<Due> l, String type, Integer month) {
        return l.stream().filter(d -> d.type().equals(type) && java.util.Objects.equals(d.periodMonth(), month))
                .findFirst().orElseThrow(() -> new AssertionError("missing " + type + " " + month));
    }

    private static final Profile COMPANY_FEB = new Profile("PTY_LTD", null, 2, false, true);

    @Test void vatCategoryPeriodEnds() {
        assertEquals(List.of(1, 3, 5, 7, 9, 11), DeadlineRules.vatPeriodEnds("A", 2));
        assertEquals(List.of(2, 4, 6, 8, 10, 12), DeadlineRules.vatPeriodEnds("B", 2));
        assertEquals(12, DeadlineRules.vatPeriodEnds("C", 2).size());
        assertEquals(List.of(2, 8), DeadlineRules.vatPeriodEnds("D", 2));
        assertEquals(List.of(6), DeadlineRules.vatPeriodEnds("E", 6));
        assertEquals(List.of(2, 6, 10), DeadlineRules.vatPeriodEnds("F", 2));
        assertTrue(DeadlineRules.vatPeriodEnds("X", 2).isEmpty());
    }

    @Test void vatIsDueLastBusinessDayOfNextMonth() {
        Profile p = new Profile("PTY_LTD", "C", 2, false, false);
        List<Due> l = gen(p, 2026);
        // Jan period -> 28 Feb 2026 is a Saturday -> Friday 27 Feb
        assertEquals(LocalDate.of(2026, 2, 27), find(l, "VAT201", 1).adjusted());
        // Mar period -> 30 Apr 2026 Thursday
        assertEquals(LocalDate.of(2026, 4, 30), find(l, "VAT201", 3).adjusted());
        // Nov period -> 31 Dec 2026 Thursday
        assertEquals(LocalDate.of(2026, 12, 31), find(l, "VAT201", 11).adjusted());
        // Dec period -> due January of the next year, 31 Jan 2027 is a Sunday -> Fri 29 Jan
        assertEquals(LocalDate.of(2027, 1, 29), find(l, "VAT201", 12).adjusted());
    }

    @Test void vatAandBDiffer() {
        List<Due> a = gen(new Profile("PTY_LTD", "A", 2, false, false), 2026);
        List<Due> b = gen(new Profile("PTY_LTD", "B", 2, false, false), 2026);
        assertEquals(6, a.stream().filter(d -> d.type().equals("VAT201")).count());
        find(a, "VAT201", 1); find(b, "VAT201", 2);
        assertThrows(AssertionError.class, () -> find(a, "VAT201", 2));
    }

    @Test void noVatCategoryNoVatDeadlines() {
        assertTrue(gen(COMPANY_FEB, 2026).stream().noneMatch(d -> d.type().equals("VAT201")));
    }

    @Test void emp201IsForTheMonthBeforeDueOnThe7th() {
        List<Due> l = gen(new Profile("PTY_LTD", null, 2, true, false), 2026);
        // January payroll -> 7 Feb 2026 is a Saturday -> Friday 6 Feb
        assertEquals(LocalDate.of(2026, 2, 6), find(l, "EMP201", 1).adjusted());
        // March payroll -> 7 Apr 2026 Tuesday (3 Apr holiday does not matter)
        assertEquals(LocalDate.of(2026, 4, 7), find(l, "EMP201", 3).adjusted());
        // December payroll -> 7 Jan 2027
        assertEquals(LocalDate.of(2027, 1, 7), find(l, "EMP201", 12).raw());
        assertEquals(12, l.stream().filter(d -> d.type().equals("EMP201")).count());
    }

    @Test void emp501InterimAndAnnual() {
        List<Due> l = gen(new Profile("PTY_LTD", null, 2, true, false), 2026);
        assertEquals(LocalDate.of(2026, 5, 29), find(l, "EMP501", null).adjusted()); // 31 May is a Sunday
        assertEquals(LocalDate.of(2026, 10, 30), find(l, "EMP501", 8).adjusted());   // 31 Oct is a Saturday
    }

    @Test void noStaffNoPayeReturns() {
        assertTrue(gen(COMPANY_FEB, 2026).stream().noneMatch(d -> d.type().startsWith("EMP")));
    }

    @Test void provisionalTaxFebruaryYearEnd() {
        List<Due> l = gen(COMPANY_FEB, 2026); // tax year ending Feb 2026
        assertEquals(LocalDate.of(2025, 8, 31), find(l, "IRP6_P1", null).raw());       // six months after 1 Mar 2025
        assertEquals(LocalDate.of(2026, 2, 27), find(l, "IRP6_P2", null).adjusted());  // 28 Feb is a Saturday
        assertEquals(LocalDate.of(2026, 9, 30), find(l, "IRP6_P3", null).raw());
    }

    @Test void provisionalTaxMayYearEnd() {
        // SARS example: 31 May year-end -> P1 30 Nov, P2 31 May, P3 30 Nov
        List<Due> l = gen(new Profile("PTY_LTD", null, 5, false, true), 2024);
        assertEquals(LocalDate.of(2023, 11, 30), find(l, "IRP6_P1", null).raw());
        assertEquals(LocalDate.of(2024, 5, 31), find(l, "IRP6_P2", null).raw());
        assertEquals(LocalDate.of(2024, 11, 30), find(l, "IRP6_P3", null).raw());
    }

    @Test void notProvisionalNoIrp6() {
        assertTrue(gen(new Profile("INDIVIDUAL", null, 2, false, false), 2026).stream().noneMatch(d -> d.type().startsWith("IRP6")));
    }

    @Test void itr14OnlyForCompaniesTwelveMonthsAfterYearEnd() {
        Due d = find(gen(COMPANY_FEB, 2026), "ITR14", null);
        assertEquals(LocalDate.of(2027, 2, 28), d.raw());
        assertTrue(gen(new Profile("TRUST", null, 2, false, true), 2026).stream().noneMatch(x -> x.type().equals("ITR14")));
        assertTrue(gen(new Profile("SOLE_PROP", null, 2, false, false), 2026).stream().noneMatch(x -> x.type().equals("ITR14")));
        assertTrue(gen(new Profile("CC", null, 2, false, false), 2026).stream().anyMatch(x -> x.type().equals("ITR14")));
    }

    @Test void adjustMovesBackOverWeekendsAndHolidays() {
        // Mon 2026-12-28 is fine; Sat 26 Dec + Fri 25 Dec holiday -> Thu 24 Dec
        assertEquals(LocalDate.of(2026, 12, 24), DeadlineRules.adjust(LocalDate.of(2026, 12, 26), HOL::contains));
        assertEquals(LocalDate.of(2026, 12, 28), DeadlineRules.adjust(LocalDate.of(2026, 12, 28), HOL::contains));
    }
}
