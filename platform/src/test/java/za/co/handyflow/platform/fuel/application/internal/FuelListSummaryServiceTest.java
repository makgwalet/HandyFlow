package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FuelListSummaryServiceTest {
    @Test
    void aMonthIsSouthAfricanTimeNotUtc() {
        Instant[] r = FuelListSummaryService.monthRange(YearMonth.of(2026, 12));
        // 1 Dec 00:00 SAST is 30 Nov 22:00 UTC
        assertEquals(Instant.parse("2026-11-30T22:00:00Z"), r[0]);
        assertEquals(Instant.parse("2026-12-31T22:00:00Z"), r[1]);
    }

    @Test
    void decemberRollsIntoJanuary() {
        Instant[] r = FuelListSummaryService.monthRange(YearMonth.of(2026, 12));
        assertTrue(r[1].isAfter(r[0]));
    }

    @Test
    void sameVehicleIsOneRecipientHoweverTheNameWasTyped() {
        UUID v = UUID.randomUUID();
        assertEquals(FuelRecipientKey.of(v, null, null, "Truck 1"), FuelRecipientKey.of(v, null, null, "truck  one"));
        assertEquals(FuelRecipientKey.of(null, null, null, "Truck 1"), FuelRecipientKey.of(null, null, null, "  truck   1 "));
        assertNotEquals(FuelRecipientKey.of(UUID.randomUUID(), null, null, "Bakkie"), FuelRecipientKey.of(UUID.randomUUID(), null, null, "Bakkie"));
        assertEquals("unassigned", FuelRecipientKey.of(null, null, null, " "));
    }
}
