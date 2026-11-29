package za.co.handyflow.platform.ap.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ApTodayBoundsTest {

    @Test void boundsContainEveryCompanysDay() {
        for (String z : new String[]{"Africa/Johannesburg", "Pacific/Kiritimati", "Pacific/Pago_Pago", "America/Los_Angeles", "UTC"}) {
            for (String at : new String[]{"2026-11-10T00:00:00Z", "2026-11-10T11:59:00Z", "2026-11-10T21:30:00Z", "2026-11-10T23:59:00Z"}) {
                Instant now = Instant.parse(at);
                LocalDate day = now.atZone(ZoneId.of(z)).toLocalDate();
                assertFalse(ApPaymentRules.widestToday(now).isBefore(day), z + " " + at);
                assertFalse(ApPaymentRules.earliestToday(now).isAfter(day), z + " " + at);
            }
        }
    }

    @Test void exactValues() {
        assertEquals(LocalDate.of(2026, 11, 11), ApPaymentRules.widestToday(Instant.parse("2026-11-10T10:00:00Z")));
        assertEquals(LocalDate.of(2026, 11, 9), ApPaymentRules.earliestToday(Instant.parse("2026-11-10T11:59:00Z")));
    }
}
