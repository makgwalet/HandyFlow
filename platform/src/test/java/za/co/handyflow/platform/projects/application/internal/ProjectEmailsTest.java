package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import static org.junit.jupiter.api.Assertions.*;

class ProjectEmailsTest {
    static final Brand BRAND = new Brand("Mokoena Construction", "#1B3A6B", null, "", null, "011 555 0142");

    @Test
    void riskEmailIsBrandedAsTheCompanyNotHandyFlowProjectManagement() {
        String html = CustomerEmail.html(BRAND, ProjectEmails.riskEscalated("Kya Sand", "Late steel", "RED", "https://app.example.com"));
        assertTrue(html.contains("Mokoena Construction"));
        assertTrue(html.contains("Risk escalated to RED"));
        assertTrue(html.contains("https://app.example.com/projects"));
        assertFalse(html.contains("Project Management"));
    }

    @Test
    void whatPeopleTypeIsEscaped() {
        Content c = ProjectEmails.rfiAssigned("<b>Site</b>", "RFI-1", "<script>alert(1)</script>", "A & B", "https://app.example.com");
        String html = CustomerEmail.html(BRAND, c);
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("&lt;script&gt;"));
    }

    @Test
    void noFrontendAddressMeansNoButtonRatherThanABrokenLink() {
        Content c = ProjectEmails.milestoneOverdue("P", "Slab", "1 Dec 2026", "");
        assertNull(c.button());
        assertNull(ProjectEmails.rfiSubmitted("P", "RFI-2", "T", null).button());
    }

    @Test
    void portalInviteNamesTheCompanyAndTheClient() {
        Content c = ProjectEmails.portalInvite("Tshwane Logistics", "Mokoena Construction", "https://app.example.com/projects/client-portal/accept-invite?token=abc");
        assertEquals("Dear Tshwane Logistics,", c.greeting());
        assertTrue(c.paragraphs().get(0).startsWith("Mokoena Construction has invited you"));
        assertEquals("Accept the invitation", c.button().label());
        assertFalse(CustomerEmail.html(BRAND, c).contains("fee notes"));
    }

    @Test
    void overdueRfiIsUrgentAndStatesTheDays() {
        Content c = ProjectEmails.rfiOverdue("P", "RFI-3", "T", "2026-12-01", 10, "https://x.example.com");
        assertEquals(CustomerEmail.Tone.URGENT, c.callout().tone());
        assertTrue(c.callout().text().contains("10 day(s)"));
    }
}
