package za.co.handyflow.platform.ap.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** From which day the stricter checks are on for everybody, and that a setting nobody can read stops the start. */
class ApPaymentSettingsTest {

    private static ApPaymentSettings with(String from, String confirmer) { return new ApPaymentSettings(null, from, confirmer); }

    @Test void onForEverybodyFromTheDay() {
        LocalDate day = LocalDate.of(2027, 1, 18);
        assertFalse(with("2027-01-18", "").forEveryone(day.minusDays(1)));
        assertTrue(with(" 2027-01-18 ", "").forEveryone(day));
        assertTrue(with("2027-01-18", "").forEveryone(day.plusYears(3)));
        for (String empty : new String[]{null, "", " "}) assertFalse(with(empty, "").forEveryone(day));
    }

    @Test void whoConfirms() {
        assertFalse(with("", null).confirmerIsNotReleaser());
        assertFalse(with("", "none").confirmerIsNotReleaser());
        assertTrue(with("", "releaser").confirmerIsNotReleaser());
        assertFalse(with("", "RELEASER").confirmerIsNotMaker());
        assertTrue(with("", "RELEASER_AND_MAKER").confirmerIsNotReleaser());
        assertTrue(with("", "RELEASER_AND_MAKER").confirmerIsNotMaker());
    }

    @Test void unreadableStopsTheStart() {
        assertThrows(RuntimeException.class, () -> with("18/01/2027", ""));
        assertThrows(RuntimeException.class, () -> with("", "MAKER"));
    }
}
