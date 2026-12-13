package za.co.handyflow.platform.bookingagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the staff endpoints against the mistake that made 18 of them fail for every user: hasAuthority(...) takes ONE name, so a list of
 * names inside it never evaluates. Several names need hasAnyAuthority(...). Also keeps the module on its own permissions (no borrowed USER_UPDATE).
 */
class BookingAgencyAuthorityTest {

    @Test
    void every_endpoint_has_a_valid_booking_agency_permission_check() {
        int checked = 0;
        for (Method m : BookingAgencyController.class.getDeclaredMethods()) {
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            if (pa == null) continue;
            String e = pa.value();
            checked++;
            assertFalse(e.matches(".*hasAuthority\\('[^']*',.*"), m.getName() + " lists several names in hasAuthority: " + e);
            assertTrue(e.contains("BOOKINGAGENCY_"), m.getName() + " does not use a booking agency permission: " + e);
            assertFalse(e.contains("USER_UPDATE"), m.getName() + " borrows USER_UPDATE: " + e);
        }
        assertTrue(checked >= 25, "expected the staff endpoints to be checked, found " + checked);
    }
}
