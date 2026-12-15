package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SelfServiceRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    @Test
    void tokens_have_the_expected_shape_and_do_not_repeat() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String t = SelfServiceRules.newToken();
            assertEquals(32, t.length());
            assertTrue(SelfServiceRules.looksLikeToken(t));
            assertTrue(seen.add(t));
        }
    }

    @Test
    void junk_is_not_a_token() {
        assertFalse(SelfServiceRules.looksLikeToken(null));
        assertFalse(SelfServiceRules.looksLikeToken(""));
        assertFalse(SelfServiceRules.looksLikeToken("short"));
        assertFalse(SelfServiceRules.looksLikeToken("a".repeat(31)));
        assertFalse(SelfServiceRules.looksLikeToken("a".repeat(33)));
        assertFalse(SelfServiceRules.looksLikeToken("a".repeat(31) + "!"));
        assertFalse(SelfServiceRules.looksLikeToken("a".repeat(31) + "/"));
        assertTrue(SelfServiceRules.looksLikeToken("A".repeat(16) + "z_-".repeat(5) + "9"));
    }

    @Test
    void a_booking_can_be_changed_until_the_cutoff() {
        assertTrue(SelfServiceRules.canChange("CONFIRMED", NOW.plusHours(48), NOW, 24));
        assertTrue(SelfServiceRules.canChange("CONFIRMED", NOW.plusHours(24), NOW, 24));   // exactly at the cut-off is still allowed
        assertFalse(SelfServiceRules.canChange("CONFIRMED", NOW.plusHours(24).minusMinutes(1), NOW, 24));
        assertFalse(SelfServiceRules.canChange("CONFIRMED", NOW.minusHours(1), NOW, 24));
    }

    @Test
    void a_waiting_booking_can_be_changed_but_finished_ones_cannot() {
        assertTrue(SelfServiceRules.canChange("PENDING", NOW.plusDays(3), NOW, 24));
        for (String s : new String[]{"CANCELLED", "COMPLETED", "NO_SHOW"}) assertFalse(SelfServiceRules.canChange(s, NOW.plusDays(3), NOW, 24));
    }

    @Test
    void a_zero_cutoff_allows_changes_until_the_start() {
        assertTrue(SelfServiceRules.canChange("CONFIRMED", NOW.plusMinutes(1), NOW, 0));
        assertTrue(SelfServiceRules.canChange("CONFIRMED", NOW, NOW, 0));
        assertFalse(SelfServiceRules.canChange("CONFIRMED", NOW.minusMinutes(1), NOW, 0));
    }

    @Test
    void the_cutoff_setting_is_kept_in_range() {
        assertEquals(24, SelfServiceRules.cutoff(null));
        assertEquals(24, SelfServiceRules.cutoff(-5));
        assertEquals(0, SelfServiceRules.cutoff(0));
        assertEquals(6, SelfServiceRules.cutoff(6));
        assertEquals(720, SelfServiceRules.cutoff(100000));
    }

    @Test
    void the_cutoff_sentence_reads_naturally() {
        assertEquals("You can change or cancel until the booking starts.", SelfServiceRules.cutoffText(0));
        assertEquals("You can change or cancel up to 1 hour before the booking.", SelfServiceRules.cutoffText(1));
        assertEquals("You can change or cancel up to 6 hours before the booking.", SelfServiceRules.cutoffText(6));
        assertEquals("You can change or cancel up to 1 day before the booking.", SelfServiceRules.cutoffText(24));
        assertEquals("You can change or cancel up to 2 days before the booking.", SelfServiceRules.cutoffText(48));
    }

    @Test
    void the_cancel_reason_is_cleaned() {
        assertEquals("Cancelled by the customer", SelfServiceRules.cancelReason(null));
        assertEquals("Cancelled by the customer", SelfServiceRules.cancelReason("   \n "));
        assertEquals("Cancelled by the customer: sick", SelfServiceRules.cancelReason("  sick\n"));
        assertEquals("Cancelled by the customer: a b", SelfServiceRules.cancelReason("a\r\nb"));
        assertTrue(SelfServiceRules.cancelReason("x".repeat(500)).length() <= "Cancelled by the customer: ".length() + 300);
    }
}
