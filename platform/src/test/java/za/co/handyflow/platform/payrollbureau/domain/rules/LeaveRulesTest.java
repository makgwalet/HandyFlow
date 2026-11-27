package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class LeaveRulesTest {
    private final LocalDate today = LocalDate.of(2026, 11, 27);
    private BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void workingDaysSkipWeekendsAndHolidays() {
        // Mon 7 Dec 2026 to Sun 13 Dec: five working days
        assertEquals(0, LeaveRules.workingDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), x -> false).compareTo(d("5")));
        // 16 December is a holiday (Day of Reconciliation)
        Set<LocalDate> hol = Set.of(LocalDate.of(2026, 12, 16));
        assertEquals(0, LeaveRules.workingDays(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18), hol::contains).compareTo(d("4")));
        assertEquals(0, LeaveRules.workingDays(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13), x -> false).compareTo(d("0")));
        assertEquals(0, LeaveRules.workingDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7), x -> false).compareTo(d("1")));
    }
    @Test void accrualIsATwelfthPerCompletedMonth() {
        assertEquals(0, LeaveRules.accrued(d("15"), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 7, 1)).compareTo(d("7.50")));
        assertEquals(0, LeaveRules.accrued(d("15"), LocalDate.of(2026, 1, 15), LocalDate.of(2026, 7, 14)).compareTo(d("6.25")));
        assertEquals(0, LeaveRules.accrued(d("10"), LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)).compareTo(d("10.00")));
    }
    @Test void noAccrualBeforeStartOrWithoutDates() {
        assertEquals(0, LeaveRules.accrued(d("15"), LocalDate.of(2027, 1, 1), today).signum());
        assertEquals(0, LeaveRules.accrued(d("15"), null, today).signum());
        assertEquals(0, LeaveRules.accrued(null, LocalDate.of(2026, 1, 1), today).signum());
    }
    @Test void balance() { assertEquals(0, LeaveRules.balance(d("7.5"), d("2"), d("3")).compareTo(d("6.5"))); }
    @Test void overBalance() {
        assertTrue(LeaveRules.overBalance(d("2"), d("3")));
        assertFalse(LeaveRules.overBalance(d("3"), d("3")));
        assertTrue(LeaveRules.overBalance(d("-1"), d("1")));
    }
    @Test void overlap() {
        LocalDate a = LocalDate.of(2026, 12, 7), b = LocalDate.of(2026, 12, 11);
        assertTrue(LeaveRules.overlaps(a, b, b, b.plusDays(3)));
        assertTrue(LeaveRules.overlaps(a, b, a.plusDays(1), a.plusDays(2)));
        assertFalse(LeaveRules.overlaps(a, b, b.plusDays(1), b.plusDays(3)));
    }
    @Test void requestChecks() {
        LocalDate s = LocalDate.of(2026, 12, 7);
        assertNull(LeaveRules.requestProblem(s, s.plusDays(4), d("5"), today));
        assertNotNull(LeaveRules.requestProblem(null, s, d("1"), today));
        assertNotNull(LeaveRules.requestProblem(s, s.minusDays(1), d("1"), today));
        assertNotNull(LeaveRules.requestProblem(s, s.plusDays(1), d("0"), today));
        assertNotNull(LeaveRules.requestProblem(today.minusDays(500), today.minusDays(499), d("1"), today));
        assertNotNull(LeaveRules.requestProblem(s, s.plusDays(400), d("100"), today));
    }
    @Test void approveNeedsAReasonWhenOverBalance() {
        assertNull(LeaveRules.approveProblem("REQUESTED", false, null));
        assertNotNull(LeaveRules.approveProblem("REQUESTED", true, null));
        assertNotNull(LeaveRules.approveProblem("REQUESTED", true, "ok"));
        assertNull(LeaveRules.approveProblem("REQUESTED", true, "Unpaid shortfall agreed with client"));
        assertNotNull(LeaveRules.approveProblem("APPROVED", false, null));
    }
    @Test void rejectAndCancel() {
        assertNull(LeaveRules.rejectProblem("REQUESTED", "Busy period"));
        assertNotNull(LeaveRules.rejectProblem("REQUESTED", ""));
        assertNotNull(LeaveRules.rejectProblem("APPROVED", "Busy period"));
        assertNull(LeaveRules.cancelProblem("APPROVED", "Employee changed plans"));
        assertNull(LeaveRules.cancelProblem("REQUESTED", "Employee changed plans"));
        assertNotNull(LeaveRules.cancelProblem("REJECTED", "Employee changed plans"));
        assertNotNull(LeaveRules.cancelProblem("APPROVED", " "));
    }
    @Test void typeChecks() {
        assertNull(LeaveRules.typeProblem("STUDY", "Study leave", d("5")));
        assertNotNull(LeaveRules.typeProblem("study", "Study leave", d("5")));
        assertNotNull(LeaveRules.typeProblem("S", "Study leave", d("5")));
        assertNotNull(LeaveRules.typeProblem("STUDY", "x", d("5")));
        assertNotNull(LeaveRules.typeProblem("STUDY", "Study leave", d("-1")));
        assertNotNull(LeaveRules.typeProblem("STUDY", "Study leave", d("61")));
        assertNotNull(LeaveRules.typeProblem("STUDY", "Study leave", d("1.234")));
    }
    @Test void adjustmentChecks() {
        assertNull(LeaveRules.adjustmentProblem(d("5"), "Opening balance from old system"));
        assertNull(LeaveRules.adjustmentProblem(d("-2"), "Correction"));
        assertNotNull(LeaveRules.adjustmentProblem(d("0"), "Opening balance from old system"));
        assertNotNull(LeaveRules.adjustmentProblem(d("5"), "no"));
        assertNotNull(LeaveRules.adjustmentProblem(d("500"), "Opening balance from old system"));
    }
    @Test void defaultsExist() { assertEquals(3, LeaveRules.DEFAULTS.size()); }
}
