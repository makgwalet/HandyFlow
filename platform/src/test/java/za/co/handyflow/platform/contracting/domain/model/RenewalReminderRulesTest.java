package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RenewalReminderRulesTest {
    @Test
    void thresholdsStartAtTheContractsOwnNoticePeriod() {
        assertEquals(List.of(30, 14, 7, 1), RenewalReminderRules.thresholds(30));
        assertEquals(List.of(90, 14, 7, 1), RenewalReminderRules.thresholds(90));
        assertEquals(List.of(10, 7, 1), RenewalReminderRules.thresholds(10));
        assertEquals(List.of(1), RenewalReminderRules.thresholds(0));
        assertEquals(List.of(365, 14, 7, 1), RenewalReminderRules.thresholds(5000));
    }

    @Test
    void firstReminderIsStoredUnderTheThirtyMarkWhateverItsLength() {
        assertEquals(30, RenewalReminderRules.markerFor(90, 90));
        assertEquals(30, RenewalReminderRules.markerFor(10, 10));
        assertEquals(14, RenewalReminderRules.markerFor(90, 14));
    }

    @Test
    void nothingIsDueBeforeTheNoticePeriodStartsOrAfterTheEnd() {
        Set<Integer> sent = new java.util.TreeSet<>();
        assertFalse(RenewalReminderRules.due(91, 90, sent::contains));
        assertTrue(RenewalReminderRules.due(90, 90, sent::contains));
        assertFalse(RenewalReminderRules.due(-1, 90, sent::contains));
    }

    @Test
    void aLateContractGetsOneReminderNotFourInARow() {
        Set<Integer> sent = new java.util.TreeSet<>();
        assertTrue(RenewalReminderRules.due(6, 30, sent::contains));
        sent.addAll(RenewalReminderRules.markersToSet(6, 30));     // 30, 14 and 7 are all reached, only 1 is not
        assertEquals(new java.util.TreeSet<>(List.of(30, 14, 7)), sent);
        assertFalse(RenewalReminderRules.due(5, 30, sent::contains));
        assertTrue(RenewalReminderRules.due(1, 30, sent::contains));
    }

    @Test
    void anEarlyNoticePeriodStillRemindsAtTheLaterSteps() {
        Set<Integer> sent = new java.util.TreeSet<>(RenewalReminderRules.markersToSet(90, 90));
        assertEquals(new java.util.TreeSet<>(List.of(30)), sent);
        assertFalse(RenewalReminderRules.due(60, 90, sent::contains));
        assertTrue(RenewalReminderRules.due(14, 90, sent::contains));
    }
}
