package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.MethodologyStarters;

import static org.junit.jupiter.api.Assertions.*;

class MethodologyStartersTest {
    @Test void bundledContentPassesTheLibrarysOwnRules() { assertNull(MethodologyStarters.selfCheck()); }

    @Test void everyStarterCarriesTheUnreviewedNotice() {
        for (MethodologyStarters.Starter s : MethodologyStarters.ALL) {
            assertTrue(s.description().contains("Nobody qualified has reviewed"), s.name());
            if (s.body() != null) assertTrue(s.body().startsWith(MethodologyStarters.NOTICE), s.name());
        }
    }

    @Test void noStarterClaimsConformityOrCitesAStandardParagraph() {
        for (MethodologyStarters.Starter s : MethodologyStarters.ALL) {
            String all = s.name() + " " + (s.body() == null ? "" : s.body().replace(MethodologyStarters.NOTICE, ""));
            for (MethodologyStarters.Proc p : s.procedures()) all += " " + p.title() + " " + p.objective();
            assertFalse(all.matches("(?s).*\\bISA\\s*\\d.*"), s.name());
            assertFalse(all.toLowerCase().contains("complies with"), s.name());
        }
    }

    @Test void thereIsAtLeastOneProgrammeAndOneWorkpaper() {
        assertTrue(MethodologyStarters.ALL.stream().anyMatch(s -> s.kind().equals("PROGRAMME")));
        assertTrue(MethodologyStarters.ALL.stream().anyMatch(s -> s.kind().equals("WORKPAPER")));
    }
}
