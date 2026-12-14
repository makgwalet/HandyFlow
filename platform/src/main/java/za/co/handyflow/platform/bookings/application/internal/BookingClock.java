package za.co.handyflow.platform.bookings.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/** "Now" on the business's own clock, not the server's. One zone for the module until a per-business setting exists. */
@Component
public class BookingClock {

    private final ZoneId zone;

    public BookingClock(@Value("${handyflow.bookings.zone:Africa/Johannesburg}") String zone) {
        this.zone = ZoneId.of(zone);
    }

    public ZoneId zone() { return zone; }

    public LocalDateTime now() { return LocalDateTime.now(zone); }
}
