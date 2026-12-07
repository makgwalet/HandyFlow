package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import static org.junit.jupiter.api.Assertions.*;

class FuelPortalInviteEmailTest {

    private static String all(Content c) {
        return String.join(" ", c.preheader(), c.heading(), c.greeting(), String.join(" ", c.paragraphs()), c.footnote());
    }

    @Test @DisplayName("names the supplier and the customer, and is about orders and deliveries, not fee notes or compliance")
    void wording() {
        Content c = FuelPortalInviteEmail.content("Karoo Fuels", "Boer Transport", "https://app.example.com/fuel/portal/auth/accept-invite?token=abc");
        String text = all(c);
        assertTrue(text.contains("Karoo Fuels"));
        assertEquals("Hello Boer Transport,", c.greeting());
        assertTrue(text.toLowerCase().contains("orders"));
        assertTrue(text.toLowerCase().contains("deliveries"));
        assertFalse(text.toLowerCase().contains("fee note"));
        assertFalse(text.toLowerCase().contains("compliance"));
        assertFalse(text.contains("Fuel has invited"));
    }

    @Test @DisplayName("the button carries the accept link, and the expiry matches the 7-day grant")
    void button() {
        Content c = FuelPortalInviteEmail.content("Karoo Fuels", "Boer Transport", "https://x.example/accept?token=t1");
        assertEquals("https://x.example/accept?token=t1", c.button().url());
        assertTrue(c.footnote().contains("7 days"));
    }

    @Test @DisplayName("copes with a missing supplier or customer name")
    void blanks() {
        Content c = FuelPortalInviteEmail.content(null, " ", "https://x.example/a");
        assertEquals("Hello,", c.greeting());
        assertTrue(all(c).contains("Your fuel supplier"));
        assertEquals("Your fuel supplier: your fuel customer portal", FuelPortalInviteEmail.subject(""));
        assertEquals("Karoo Fuels: your fuel customer portal", FuelPortalInviteEmail.subject(" Karoo Fuels "));
    }
}
