package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SnagRulesTest {

    @Test void openSnagCanBeStartedResolvedOrRejected() {
        assertNull(SnagRules.actionProblem("OPEN", "START"));
        assertNull(SnagRules.actionProblem("OPEN", "resolve"));
        assertNull(SnagRules.actionProblem("OPEN", " REJECT "));
    }

    @Test void startedSnagCanBeResolvedOrRejectedButNotStartedAgain() {
        assertNotNull(SnagRules.actionProblem("IN_PROGRESS", "START"));
        assertNull(SnagRules.actionProblem("IN_PROGRESS", "RESOLVE"));
        assertNull(SnagRules.actionProblem("IN_PROGRESS", "REJECT"));
    }

    @Test void resolvedAndRejectedAreFinal() {
        for (String s : new String[]{"RESOLVED", "REJECTED"})
            for (String a : new String[]{"START", "RESOLVE", "REJECT"})
                assertNotNull(SnagRules.actionProblem(s, a), s + " " + a);
        assertTrue(SnagRules.actionProblem("RESOLVED", "RESOLVE").contains("already resolved"));
    }

    @Test void unknownActionIsRefused() {
        assertTrue(SnagRules.actionProblem("OPEN", "DELETE").startsWith("Unknown snag action"));
        assertNotNull(SnagRules.actionProblem("OPEN", null));
    }

    @Test void photoLinks() {
        assertNull(SnagRules.photoProblem("https://files.example.com/a.jpg", 0));
        assertNull(SnagRules.photoProblem("/api/v1/files/abc", 3));
        assertNotNull(SnagRules.photoProblem("javascript:alert(1)", 0));
        assertNotNull(SnagRules.photoProblem("data:image/png;base64,AAAA", 0));
        assertNotNull(SnagRules.photoProblem("//evil.example.com/x.jpg", 0));
        assertNotNull(SnagRules.photoProblem("http://plain.example.com/x.jpg", 0));
        assertNotNull(SnagRules.photoProblem("https://a.example.com/x y.jpg", 0));
        assertNotNull(SnagRules.photoProblem("https://a.example.com/\"onload=1", 0));
        assertNotNull(SnagRules.photoProblem("  ", 0));
        assertNotNull(SnagRules.photoProblem(null, 0));
        assertNotNull(SnagRules.photoProblem("https://a.example.com/x.jpg", SnagRules.MAX_PHOTOS));
        assertNotNull(SnagRules.photoProblem("https://a.example.com/" + "x".repeat(2000), 0));
    }

    @Test void photoFiles() {
        assertNull(SnagRules.fileProblem("image/jpeg", "site.JPG", 2_000_000, 0));
        assertNull(SnagRules.fileProblem("image/heic", "IMG_1.heic", 2_000_000, 19));
        assertNotNull(SnagRules.fileProblem("image/jpeg", "site.jpg", 0, 0));
        assertNotNull(SnagRules.fileProblem("image/jpeg", "site.jpg", SnagRules.MAX_PHOTO_BYTES + 1, 0));
        assertNotNull(SnagRules.fileProblem("application/pdf", "plan.pdf", 1000, 0));
        assertNotNull(SnagRules.fileProblem("image/svg+xml", "x.svg", 1000, 0));      // SVG can carry script
        assertNotNull(SnagRules.fileProblem("image/jpeg", "evil.html", 1000, 0));      // type and name must both be a photo
        assertNotNull(SnagRules.fileProblem(null, null, 1000, 0));
        assertNotNull(SnagRules.fileProblem("image/png", "a.png", 1000, SnagRules.MAX_PHOTOS));
    }
}
