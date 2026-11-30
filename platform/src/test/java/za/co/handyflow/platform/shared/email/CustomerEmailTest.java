package za.co.handyflow.platform.shared.email;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CustomerEmailTest {

    private static final Brand BRAND = new Brand("Acme <Security> & Sons", "#0D9488", null, "", "accounts@acme.co.za", "011 555 0100 · accounts@acme.co.za");
    private static Content content(String greeting, Button b) {
        return new Content("pre", "Invoice INV-1", greeting, List.of("Para <b>one</b>"), List.of(new Fact("Amount", "R 100.00")),
                new Callout(Tone.WARN, "5 days overdue."), b, "Reply to us");
    }

    @Test void theHeaderShowsTheTenantNotHandyFlow() {
        String h = CustomerEmail.html(BRAND, content("Hi Sam,", null));
        assertTrue(h.contains("Acme &lt;Security&gt; &amp; Sons"));
        assertFalse(h.contains("Your Business Operating System"));
        assertTrue(h.contains("background:#0D9488"));
        assertTrue(h.contains("Sent on behalf of Acme &lt;Security&gt; &amp; Sons with HandyFlow."));
    }

    @Test void everyPieceOfTextIsEscaped() {
        Content c = new Content(null, "<script>x</script>", "Hi <img src=x>,", List.of("a \"quoted\" <i>word</i>"), List.of(new Fact("<l>", "<v>")),
                new Callout(Tone.INFO, "<c>"), null, "<f>");
        String h = CustomerEmail.html(BRAND, c);
        assertFalse(h.contains("<script>x"));
        assertFalse(h.contains("<img src=x>"));
        assertFalse(h.contains("<i>word"));
        assertTrue(h.contains("&lt;script&gt;x&lt;/script&gt;"));
        assertTrue(h.contains("&quot;quoted&quot;"));
        assertTrue(h.contains("&lt;v&gt;"));
    }

    @Test void aLogoIsShownAsAnInlineImage() {
        Brand b = new Brand("Acme", "#0D9488", "company-logo", "", null, "");
        String h = CustomerEmail.html(b, content("Hi,", null));
        assertTrue(h.contains("src=\"cid:company-logo\""));
        assertFalse(CustomerEmail.html(BRAND, content("Hi,", null)).contains("cid:"));
    }

    @Test void aBadAccentFallsBackToTheDefault() {
        assertEquals("#1B3A6B", new Brand("A", "red;}</style>", null, null, null, null).accent());
        assertEquals("#1B3A6B", new Brand("A", null, null, null, null, null).accent());
    }

    @Test void aBlankCompanyNeverBecomesYourSupplierInTheHeaderOfAKnownTenant() {
        assertEquals("Your supplier", new Brand(" ", null, null, null, null, null).companyName());
    }

    @Test void onlyWebLinksBecomeButtons() {
        assertTrue(CustomerEmail.html(BRAND, content("Hi,", new Button("Open", "https://app.handyflow.co.za/q/abc"))).contains("href=\"https://app.handyflow.co.za/q/abc\""));
        for (String bad : new String[]{"javascript:alert(1)", "data:text/html,x", "https://x.co/\"onclick=\"y", "ftp://x", null, "https://a b"}) {
            String h = CustomerEmail.html(BRAND, content("Hi,", new Button("Open", bad)));
            assertFalse(h.contains("<a href"), String.valueOf(bad));
            assertFalse(CustomerEmail.text(BRAND, content("Hi,", new Button("Open", bad))).contains("Open:"), String.valueOf(bad));
        }
    }

    @Test void theTenantSignatureReplacesTheDefaultOne() {
        Brand b = new Brand("Acme", null, null, "<p>SIG-BLOCK</p>", null, null);
        String h = CustomerEmail.html(b, content("Hi,", null));
        assertTrue(h.contains("SIG-BLOCK"));
        assertFalse(h.contains("Kind regards,<br>"));
        assertTrue(CustomerEmail.html(BRAND, content("Hi,", null)).contains("Kind regards,<br>"));
    }

    @Test void thePlainTextVersionCarriesTheSameMessage() {
        String t = CustomerEmail.text(BRAND, content("Hi Sam,", new Button("Open", "https://x.co/q/1")));
        assertTrue(t.startsWith("Invoice INV-1\n\nHi Sam,"));
        assertTrue(t.contains("Amount: R 100.00"));
        assertTrue(t.contains("5 days overdue."));
        assertTrue(t.contains("Open: https://x.co/q/1"));
        assertTrue(t.contains("Kind regards,\nAcme <Security> & Sons"));
        assertFalse(t.contains("&amp;"));
    }

    @Test void thePreheaderIsHiddenTextAtTheTop() {
        assertTrue(CustomerEmail.html(BRAND, content("Hi,", null)).contains("display:none"));
    }
}
