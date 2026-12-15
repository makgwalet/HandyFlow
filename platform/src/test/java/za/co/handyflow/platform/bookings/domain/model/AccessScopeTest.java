package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AccessScopeTest {

    @Test void readManageOrAdminSeeEverything() {
        assertEquals(AccessScope.ALL, AccessScope.of(List.of("BOOKINGS_READ")));
        assertEquals(AccessScope.ALL, AccessScope.of(List.of("BOOKINGS_MANAGE")));
        assertEquals(AccessScope.ALL, AccessScope.of(List.of("BOOKINGS_ADMIN", "X")));
    }
    @Test void ownAloneIsLimited() {
        assertEquals(AccessScope.OWN, AccessScope.of(List.of("BOOKINGS_OWN")));
    }
    @Test void readBeatsOwn() {
        assertEquals(AccessScope.ALL, AccessScope.of(List.of("BOOKINGS_OWN", "BOOKINGS_READ")));
    }
    @Test void bookAndSetupAloneDoNotOpenTheDiary() {
        assertEquals(AccessScope.NONE, AccessScope.of(List.of("BOOKINGS_BOOK", "BOOKINGS_SETUP")));
        assertEquals(AccessScope.NONE, AccessScope.of(List.of()));
        assertEquals(AccessScope.NONE, AccessScope.of(null));
    }
    @Test void aLimitedPersonSeesOnlyTheirOwnBookings() {
        UUID me = UUID.randomUUID(), other = UUID.randomUUID();
        assertTrue(AccessScope.canSee(me, me));
        assertFalse(AccessScope.canSee(me, other));
        assertFalse(AccessScope.canSee(me, null));
        assertTrue(AccessScope.canSee(null, other));
        assertTrue(AccessScope.canSee(null, null));
    }
}
