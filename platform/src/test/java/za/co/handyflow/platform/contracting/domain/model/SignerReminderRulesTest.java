package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SignerReminderRulesTest {
    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00Z");

    @Test
    void firstReminderThreeDaysAfterTheLinkWentOut() {
        assertFalse(SignerReminderRules.due(T0, null, 0, T0.plus(Duration.ofDays(2))));
        assertTrue(SignerReminderRules.due(T0, null, 0, T0.plus(Duration.ofDays(3))));
    }

    @Test
    void thenEveryThreeDaysFromTheLastReminder() {
        Instant last = T0.plus(Duration.ofDays(3));
        assertFalse(SignerReminderRules.due(T0, last, 1, last.plus(Duration.ofDays(2))));
        assertTrue(SignerReminderRules.due(T0, last, 1, last.plus(Duration.ofDays(3))));
    }

    @Test
    void neverMoreThanThreeAndNeverBeforeALinkExists() {
        assertFalse(SignerReminderRules.due(T0, T0.plus(Duration.ofDays(9)), 3, T0.plus(Duration.ofDays(30))));
        assertFalse(SignerReminderRules.due(null, null, 0, T0.plus(Duration.ofDays(30))));
    }

    @Test
    void aLinkReissuedAfterTheLastReminderRestartsTheClock() {
        Instant reissued = T0.plus(Duration.ofDays(10));
        assertFalse(SignerReminderRules.due(reissued, T0.plus(Duration.ofDays(3)), 1, reissued.plus(Duration.ofDays(1))));
    }
}
