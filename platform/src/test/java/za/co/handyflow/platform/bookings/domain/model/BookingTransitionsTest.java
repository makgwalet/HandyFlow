package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BookingTransitionsTest {

    @Test void finishedBookingsCannotBeChangedAgain() {
        for (String s : new String[]{"COMPLETED", "CANCELLED", "NO_SHOW"}) {
            assertFalse(BookingTransitions.canComplete(s), s);
            assertFalse(BookingTransitions.canNoShow(s), s);
            assertFalse(BookingTransitions.canCancel(s), s);
            assertFalse(BookingTransitions.canStart(s), s);
            assertFalse(BookingTransitions.canConfirm(s), s);
            assertFalse(BookingTransitions.canReschedule(s), s);
        }
    }

    @Test void theUsualFlow() {
        assertTrue(BookingTransitions.canConfirm("PENDING"));
        assertFalse(BookingTransitions.canConfirm("CONFIRMED"));
        assertTrue(BookingTransitions.canStart("CONFIRMED"));
        assertFalse(BookingTransitions.canStart("PENDING"));      // used to skip confirmation
        assertTrue(BookingTransitions.canComplete("IN_PROGRESS"));
        assertTrue(BookingTransitions.canReschedule("PENDING"));
        assertTrue(BookingTransitions.canReschedule("CONFIRMED"));
        assertFalse(BookingTransitions.canReschedule("IN_PROGRESS"));
    }

    @Test void truckStopReservationsStayWorkable() {
        // Fuel creates PENDING bookings and completes, cancels or marks no-show straight from the facade.
        assertTrue(BookingTransitions.canComplete("PENDING"));
        assertTrue(BookingTransitions.canCancel("PENDING"));
        assertTrue(BookingTransitions.canNoShow("PENDING"));
        assertTrue(BookingTransitions.canCancel("IN_PROGRESS"));
        assertTrue(BookingTransitions.canNoShow("CONFIRMED"));
    }
}
