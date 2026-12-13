package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectsInviteEmailTest {

    @Test
    void theProjectsInviteNamesTheCompanyAndTalksAboutProjectsNotFeeNotes() {
        String html = EmailTemplates.projectsPortalInvite("Anglo Mine", "Kaili Builders", "https://x/accept?token=abc");
        assertTrue(html.contains("Kaili Builders"));
        assertTrue(html.contains("follow your projects online"));
        assertFalse(html.contains("fee notes"));
        assertFalse(html.contains("compliance status"));
        assertFalse(html.contains("Projects</strong> has invited"));
    }

    @Test
    void namesAreEscaped() {
        String html = EmailTemplates.projectsPortalInvite("<b>x</b>", "A & B <script>", "https://x");
        assertFalse(html.contains("<script>"));
        assertTrue(html.contains("A &amp; B"));
    }
}
