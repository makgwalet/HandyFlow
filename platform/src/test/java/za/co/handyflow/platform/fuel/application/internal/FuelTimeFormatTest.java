package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FuelTimeFormatTest {
    @Test
    void showsSouthAfricanTimeNotUtc() {
        assertEquals("Wed 2 Dec 2026 at 07:00", FuelTimeFormat.local(Instant.parse("2026-12-02T05:00:00Z")));
    }

    @Test
    void nullIsReadable() {
        assertEquals("an unknown time", FuelTimeFormat.local(null));
    }
}
