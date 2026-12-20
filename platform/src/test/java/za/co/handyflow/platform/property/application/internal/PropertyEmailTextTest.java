package za.co.handyflow.platform.property.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PropertyEmailTextTest {
    @Test
    void the_invite_names_the_landlord_the_place_and_links_to_the_accept_page() {
        String h = PropertyEmailText.portalInvite("Thandi Mokoena", "Sunrise Properties", "Sunrise Apartments", "1A",
                "https://app.example/property/portal/auth/accept-invite?token=abc");
        assertTrue(h.contains("Sunrise Properties"));
        assertTrue(h.contains("Sunrise Apartments, unit 1A"));
        assertTrue(h.contains("Thandi Mokoena"));
        assertTrue(h.contains("/property/portal/auth/accept-invite?token=abc"));
        assertFalse(h.contains("fee notes"), "the accountant wording must be gone");
        assertFalse(h.contains("compliance"), "the accountant wording must be gone");
        assertFalse(h.contains(">Property<"), "the landlord must not be the word Property");
    }

    @Test
    void typed_values_are_escaped() {
        String h = PropertyEmailText.portalInvite("<b>x</b>", "A & B <script>", "P\"1", "<1>", "https://x/?a=1&b=2");
        assertFalse(h.contains("<script>"));
        assertFalse(h.contains("<b>x</b>"));
        assertTrue(h.contains("&lt;b&gt;x&lt;/b&gt;"));
        assertTrue(h.contains("A &amp; B"));
        assertTrue(h.contains("a=1&amp;b=2"));
    }

    @Test
    void a_missing_landlord_or_property_still_reads_properly() {
        String h = PropertyEmailText.portalInvite("Sam", null, null, null, "https://x");
        assertTrue(h.contains("Your landlord"));
        assertEquals("your landlord has invited you to your tenant portal", PropertyEmailText.inviteSubject(" "));
        assertEquals("Sunrise has invited you to your tenant portal", PropertyEmailText.inviteSubject("Sunrise"));
    }
}
