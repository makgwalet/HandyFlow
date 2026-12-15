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

    private static String guard(Class<?> c, String method) {
        for (Method m : c.getDeclaredMethods()) {
            if (m.getName().equals(method) && m.getAnnotation(PreAuthorize.class) != null) return m.getAnnotation(PreAuthorize.class).value();
        }
        fail("no guarded method " + method);
        return null;
    }

    @Test
    void taking_and_closing_messages_is_booking_work_and_reading_them_needs_only_read() {
        for (String m : new String[]{"takeMessage", "closeMessage", "resendMessage"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_BOOK") && !g.contains("BILLING") && !g.contains("SETUP"), m + ": " + g);
        }
        String read = guard(BookingAgencyController.class, "messages");
        assertTrue(read.contains("BOOKINGAGENCY_READ") && read.contains("BOOKINGAGENCY_MANAGE") && read.contains("BOOKINGAGENCY_ADMIN"), read);
    }

    @Test
    void logging_an_interaction_is_booking_work_and_reading_the_log_needs_only_read() {
        String log = guard(BookingAgencyController.class, "logInteraction");
        assertTrue(log.contains("BOOKINGAGENCY_BOOK") && !log.contains("BILLING") && !log.contains("SETUP"), log);
        for (String m : new String[]{"interactions", "interactionSummary"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_READ") && g.contains("BOOKINGAGENCY_MANAGE") && g.contains("BOOKINGAGENCY_ADMIN"), m + ": " + g);
        }
    }

    @Test
    void who_may_sign_in_to_a_clients_portal_is_management_only_to_change_and_read_to_look() {
        for (String m : new String[]{"invitePortalUser", "resendPortalInvite", "revokePortalAccess"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_MANAGE") && g.contains("BOOKINGAGENCY_ADMIN") && !g.contains("BOOKINGAGENCY_READ")
                    && !g.contains("BOOKINGAGENCY_BOOK") && !g.contains("SETUP") && !g.contains("BILLING"), m + ": " + g);
        }
        String look = guard(BookingAgencyController.class, "getPortalAccessGrants");
        assertTrue(look.contains("BOOKINGAGENCY_READ") && look.contains("BOOKINGAGENCY_MANAGE"), look);
    }

    @Test
    void the_rulebook_is_setup_work_agreeing_for_the_client_is_management_and_reading_needs_only_read() {
        for (String m : new String[]{"saveRulebook", "sendRulebook", "withdrawRulebook"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_SETUP") && g.contains("BOOKINGAGENCY_MANAGE") && !g.contains("BILLING") && !g.contains("BOOKINGAGENCY_BOOK") && !g.contains("BOOKINGAGENCY_READ"), m + ": " + g);
        }
        String agree = guard(BookingAgencyController.class, "agreeRulebook");
        assertTrue(agree.contains("BOOKINGAGENCY_MANAGE") && agree.contains("BOOKINGAGENCY_ADMIN") && !agree.contains("SETUP") && !agree.contains("BOOKINGAGENCY_BOOK"), agree);
        String read = guard(BookingAgencyController.class, "rulebook");
        assertTrue(read.contains("BOOKINGAGENCY_READ") && read.contains("BOOKINGAGENCY_MANAGE") && read.contains("BOOKINGAGENCY_ADMIN"), read);
    }

    @Test
    void finding_a_client_for_a_call_needs_only_read() {
        String g = guard(BookingAgencyController.class, "lookupClients");
        assertTrue(g.contains("BOOKINGAGENCY_READ") && g.contains("BOOKINGAGENCY_MANAGE") && g.contains("BOOKINGAGENCY_ADMIN"), g);
    }

    @Test
    void the_reminder_log_is_read_only_and_needs_only_read() {
        String g = guard(BookingAgencyReminderLogController.class, "log");
        assertTrue(g.contains("BOOKINGAGENCY_READ") && g.contains("BOOKINGAGENCY_MANAGE") && g.contains("BOOKINGAGENCY_ADMIN"), g);
        for (Method m : BookingAgencyReminderLogController.class.getDeclaredMethods()) {
            assertTrue(m.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class) != null || m.isSynthetic(), m.getName() + " must be a GET");
        }
    }

    @Test
    void booking_work_setup_and_money_have_their_own_permissions() {
        for (String m : new String[]{"createBooking", "cancelBooking", "confirmBooking", "dismissChangeRequest", "rescheduleBooking", "completeBooking", "markNoShow"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_BOOK") && !g.contains("BILLING") && !g.contains("SETUP"), m + ": " + g);
        }
        for (String m : new String[]{"generateInvoice", "sendInvoice", "voidInvoice", "recordPayment", "getInvoices", "getStatement", "invoicePdf", "statementPdf", "emailCreditNote", "applyCredit", "creditOnAccount"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_BILLING") && !g.contains("BOOKINGAGENCY_BOOK") && !g.contains("BOOKINGAGENCY_READ"), m + ": " + g);
        }
        for (String m : new String[]{"createClient", "updateClient", "createResource", "createOffering", "setWeeklyHours", "addClosure"}) {
            String g = guard(BookingAgencyController.class, m);
            assertTrue(g.contains("BOOKINGAGENCY_SETUP") && !g.contains("BOOKINGAGENCY_BOOK") && !g.contains("BILLING"), m + ": " + g);
        }
    }

    @Test
    void manage_and_admin_still_open_everything_they_did_before() {
        for (Method m : BookingAgencyController.class.getDeclaredMethods()) {
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            if (pa == null || pa.value().startsWith("hasAuthority")) continue;
            assertTrue(pa.value().contains("BOOKINGAGENCY_MANAGE") && pa.value().contains("BOOKINGAGENCY_ADMIN"), m.getName() + ": " + pa.value());
        }
    }

    @Test
    void privacy_tools_are_for_administrators_only() {
        int checked = 0;
        for (Method m : BookingAgencyPrivacyController.class.getDeclaredMethods()) {
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            if (pa == null) continue;
            checked++;
            assertEquals("hasAuthority('BOOKINGAGENCY_ADMIN')", pa.value(), m.getName());
        }
        assertEquals(5, checked);
    }
}
