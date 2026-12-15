package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BookingDetailsRulesTest {
    @Test void editableWhileInPlay() {
        for (String s : new String[]{"PENDING", "CONFIRMED", "IN_PROGRESS"}) assertTrue(BookingDetailsRules.canEdit(s));
        for (String s : new String[]{"COMPLETED", "CANCELLED", "NO_SHOW"}) assertFalse(BookingDetailsRules.canEdit(s));
    }
    @Test void refusesFinished() {
        var r = BookingDetailsRules.check("NO_SHOW", "A", null);
        assertTrue(r.isPresent());
        assertEquals("NOT_EDITABLE", r.get().code());
        assertTrue(r.get().message().contains("no show"));
    }
    @Test void refusesEmptyName() {
        assertEquals("NO_NAME", BookingDetailsRules.check("PENDING", "  ", null).get().code());
        assertEquals("NO_NAME", BookingDetailsRules.check("PENDING", null, null).get().code());
    }
    @Test void checksEmailOnlyWhenGiven() {
        assertTrue(BookingDetailsRules.check("PENDING", "A", null).isEmpty());
        assertTrue(BookingDetailsRules.check("PENDING", "A", " ").isEmpty());
        assertTrue(BookingDetailsRules.check("PENDING", "A", "a@b.co.za").isEmpty());
        assertEquals("BAD_EMAIL", BookingDetailsRules.check("PENDING", "A", "a@b").get().code());
        assertEquals("BAD_EMAIL", BookingDetailsRules.check("PENDING", "A", "a b@c.com").get().code());
    }
    @Test void cleanTrimsAndBlanksBecomeNull() {
        var c = BookingDetailsRules.clean("  Thandi  ", " ", " 082 ", "");
        assertEquals("Thandi", c.name());
        assertNull(c.email());
        assertEquals("082", c.phone());
        assertNull(c.notes());
    }
}
