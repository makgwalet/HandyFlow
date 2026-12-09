package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules.Assessment;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules.Settings;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PrescriptionRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static Settings s(boolean paymentsInterrupt) { return new Settings(true, 3, 90, paymentsInterrupt, "Counsel's note", false); }

    @Test
    void offByDefaultAndNeedsASourceToSwitchOn() {
        assertFalse(PrescriptionRules.defaults().enabled());
        assertNull(PrescriptionRules.settingsProblem(PrescriptionRules.defaults()));
        assertNotNull(PrescriptionRules.settingsProblem(new Settings(true, 3, 90, false, " ", false)));
        assertNotNull(PrescriptionRules.settingsProblem(new Settings(false, 0, 90, false, null, false)));
        assertNotNull(PrescriptionRules.settingsProblem(new Settings(false, 3, 800, false, null, false)));
    }

    @Test
    void bandsFollowTheDaysLeft() {
        Assessment ok = PrescriptionRules.assess(s(false), LocalDate.of(2024, 6, 1), null, null, TODAY);
        assertEquals("OK", ok.band());
        assertEquals(LocalDate.of(2027, 6, 1), ok.expiryDate());
        Assessment soon = PrescriptionRules.assess(s(false), LocalDate.of(2024, 1, 15), null, null, TODAY);
        assertEquals("EXPIRING", soon.band());
        assertEquals(37L, soon.daysLeft());
        Assessment gone = PrescriptionRules.assess(s(false), LocalDate.of(2023, 12, 8), null, null, TODAY);
        assertEquals("EXPIRED", gone.band());
        assertEquals(-1L, gone.daysLeft());
    }

    @Test
    void theLastDayIsStillInTime() {
        Assessment a = PrescriptionRules.assess(s(false), LocalDate.of(2023, 12, 9), null, null, TODAY);
        assertEquals(0L, a.daysLeft());
        assertEquals("EXPIRING", a.band());
    }

    @Test
    void anInterruptionRestartsTheClock() {
        Assessment a = PrescriptionRules.assess(s(false), LocalDate.of(2022, 1, 1), null, LocalDate.of(2026, 3, 1), TODAY);
        assertEquals(LocalDate.of(2026, 3, 1), a.countingFrom());
        assertEquals("OK", a.band());
    }

    @Test
    void anOlderInterruptionDoesNotMoveTheClockBack() {
        Assessment a = PrescriptionRules.assess(s(false), LocalDate.of(2025, 1, 1), null, LocalDate.of(2024, 1, 1), TODAY);
        assertEquals(LocalDate.of(2025, 1, 1), a.countingFrom());
    }

    @Test
    void paymentsOnlyCountWhenTheSettingSaysSo() {
        LocalDate receipt = LocalDate.of(2026, 5, 1);
        assertEquals(LocalDate.of(2022, 1, 1), PrescriptionRules.assess(s(false), LocalDate.of(2022, 1, 1), receipt, null, TODAY).countingFrom());
        assertEquals(receipt, PrescriptionRules.assess(s(true), LocalDate.of(2022, 1, 1), receipt, null, TODAY).countingFrom());
    }

    @Test
    void noDateMeansUnknownNotOk() {
        Assessment a = PrescriptionRules.assess(s(false), null, null, null, TODAY);
        assertEquals("UNKNOWN", a.band());
        assertNull(a.expiryDate());
        assertEquals("OK", PrescriptionRules.assess(s(false), null, null, LocalDate.of(2026, 1, 1), TODAY).band());
    }

    @Test
    void leapDayDebtsExpireOnTheLastDayOfFebruary() {
        Assessment a = PrescriptionRules.assess(s(false), LocalDate.of(2024, 2, 29), null, null, TODAY);
        assertEquals(LocalDate.of(2027, 2, 28), a.expiryDate());
    }

    @Test
    void anInterruptionNeedsADateInThePastAndANote() {
        assertNull(PrescriptionRules.eventProblem(TODAY, "Acknowledged in writing", TODAY));
        assertNotNull(PrescriptionRules.eventProblem(TODAY.plusDays(1), "x", TODAY));
        assertNotNull(PrescriptionRules.eventProblem(null, "x", TODAY));
        assertNotNull(PrescriptionRules.eventProblem(TODAY, " ", TODAY));
    }
}
