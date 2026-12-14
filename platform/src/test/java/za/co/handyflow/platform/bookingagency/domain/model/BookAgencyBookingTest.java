package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BookAgencyBookingTest {
    private final LocalDateTime nine = LocalDateTime.of(2026, 12, 15, 9, 0);

    private BookAgencyBooking booking(int buffer) {
        BookAgencyBooking b = BookAgencyBooking.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "BK00001",
                "Sipho", "0821234567", null, nine, nine.plusMinutes(60), null);
        b.recordMadeBy(UUID.randomUUID(), buffer);
        return b;
    }

    @Test
    void the_buffer_blocks_time_after_the_end_but_the_end_stays_real() {
        BookAgencyBooking b = booking(15);
        assertEquals(nine.plusMinutes(60), b.getEndDatetime());
        assertEquals(nine.plusMinutes(75), b.blockedUntil());
        assertTrue(b.overlaps(nine.plusMinutes(60), nine.plusMinutes(90)));
        assertFalse(b.overlaps(nine.plusMinutes(75), nine.plusMinutes(120)));
    }

    @Test
    void only_a_confirmed_booking_can_be_cancelled_and_the_reason_is_kept() {
        BookAgencyBooking b = booking(0);
        UUID by = UUID.randomUUID();
        b.cancel("  Customer called  ", by);
        assertEquals("CANCELLED", b.getStatus());
        assertEquals("Customer called", b.getCancelReason());
        assertEquals(by, b.getCancelledBy());
        assertThrows(IllegalStateException.class, () -> b.cancel("again", by));
    }

    @Test
    void a_reschedule_keeps_the_number_and_counts_the_move() {
        BookAgencyBooking b = booking(10);
        UUID newResource = UUID.randomUUID();
        b.reschedule(newResource, nine.plusDays(1), nine.plusDays(1).plusMinutes(60), 10, UUID.randomUUID());
        assertEquals("BK00001", b.getBookingNumber());
        assertEquals(newResource, b.getResourceId());
        assertEquals(1, b.getRescheduledCount());
        assertEquals(nine.plusDays(1), b.getStartDatetime());
    }

    @Test
    void a_cancelled_booking_cannot_be_moved() {
        BookAgencyBooking b = booking(0);
        b.cancel(null, null);
        assertThrows(IllegalStateException.class, () -> b.reschedule(UUID.randomUUID(), nine, nine.plusMinutes(30), 0, null));
    }
}
