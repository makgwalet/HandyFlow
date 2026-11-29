package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class LatestPossibleTodayTest {

    @Test void isTheDayInTheFurthestAheadZone() {
        // 23:00 UTC on the 10th is already the 11th in UTC+14, and no company can be further ahead than that
        assertEquals(LocalDate.of(2026, 11, 11), RecurringQueueRules.latestPossibleToday(Instant.parse("2026-11-10T23:00:00Z")));
        assertEquals(LocalDate.of(2026, 11, 10), RecurringQueueRules.latestPossibleToday(Instant.parse("2026-11-10T09:59:00Z")));
    }

    @Test void neverBehindAnyCompanyDay() {
        for (String z : new String[]{"Africa/Johannesburg", "Pacific/Kiritimati", "Pacific/Pago_Pago", "UTC"}) {
            for (String at : new String[]{"2026-11-10T00:00:00Z", "2026-11-10T11:59:00Z", "2026-11-10T21:30:00Z", "2026-11-10T23:59:00Z"}) {
                Instant now = Instant.parse(at);
                assertFalse(RecurringQueueRules.latestPossibleToday(now).isBefore(now.atZone(ZoneId.of(z)).toLocalDate()), z + " " + at);
            }
        }
    }
}
