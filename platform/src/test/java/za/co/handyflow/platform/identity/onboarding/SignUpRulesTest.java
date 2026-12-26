package za.co.handyflow.platform.identity.onboarding;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.onboarding.SetupStep.Need;
import za.co.handyflow.platform.shared.FrontendLinks;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SignUpRulesTest {

    @Test @DisplayName("The web address comes from the business name")
    void slugs() {
        Map.of("Zeta Earthmoving", "zeta-earthmoving", "Café Mokoena & Seuns (Pty) Ltd", "cafe-mokoena-and-seuns", "Thandi's Salon CC", "thandis-salon", "Blue Sky PTY LTD.", "blue-sky",
                "  --A1 Fuel--  ", "a1-fuel", "X", "company-x", "Admin", "company-admin", "食品", "company").forEach((name, slug) -> assertEquals(slug, SlugRules.from(name)));
        String longest = SlugRules.from("Very Long Name Of A Company That Goes On And On And Never Seems To Come To An End");
        assertTrue(longest.length() <= SlugRules.LONGEST && !longest.endsWith("-"), longest);
        assertEquals("company", SlugRules.from(null));
    }

    @Test @DisplayName("Two companies may have the same name")
    void slugsAreUnique() {
        assertEquals("zeta", SlugRules.free("Zeta", s -> false));
        assertEquals("zeta-3", SlugRules.free("Zeta", Set.of("zeta", "zeta-2")::contains));
        assertTrue(SlugRules.free("Zeta", s -> s.matches("zeta(-\\d+)?") && s.length() < 9).matches("[a-z0-9-]{3,100}"));
    }

    @Test @DisplayName("One name, two names, or more")
    void names() {
        assertEquals(List.of("Thandi", "Mokoena van Wyk"), List.of(Registration.split("  Thandi  Mokoena van Wyk ")));
        assertEquals(List.of("Madiba", ""), List.of(Registration.split("Madiba")));
    }

    @Test @DisplayName("Sole owner: the module, the first invoice and two-step sign-in; nothing about teams, branches or roles")
    void soleOwner() {
        assertEquals(List.of("MODULE:fuel", "MODULE:invoicing", "TWO_FACTOR"), List.copyOf(SetupStep.plan(SizeBand.ONE, List.of("fuel", "invoicing")).keySet()));
        assertEquals(Need.OFFERED, SetupStep.TWO_FACTOR.need(SizeBand.Journey.SOLE_OWNER));
    }

    @Test @DisplayName("Which steps apply to whom, as in the table of tab 2")
    void steps() {
        String[][] table = {{"VERIFY_EMAIL", "M", "M", "M"}, {"BUSINESS_DETAILS", "O", "M", "M"}, {"BRANCHES", "O", "M", "M"}, {"DEPARTMENTS", "O", "M", "M"}, {"INVITE_TEAM", "M", "O", ""}, {"IMPORT_PEOPLE", "O", "M", "M"},
                {"SINGLE_SIGN_ON", "", "O", "M"}, {"ROLES", "M", "M", "M"}, {"APPROVAL_RULES", "O", "M", "M"}, {"TWO_FACTOR", "M", "M", "M"}};
        SizeBand[] bands = {SizeBand.TO_10, SizeBand.TO_50, SizeBand.OVER_250};
        for (String[] row : table) for (int i = 0; i < 3; i++) {
            Need need = SetupStep.plan(bands[i], List.of()).get(row[0]);
            assertEquals(row[i + 1], need == null ? "" : need == Need.MUST ? "M" : "O", row[0] + " " + bands[i]);
        }
        assertEquals(SetupStep.plan(SizeBand.TO_50, List.of()), SetupStep.plan(SizeBand.TO_250, List.of()));
    }

    @Test @DisplayName("What is asked for anyway when signing in or sending cannot be skipped")
    void skipping() {
        for (SetupStep s : SetupStep.values()) assertEquals(s != SetupStep.TWO_FACTOR && s != SetupStep.VERIFY_EMAIL, s.canSkip, s.name());
    }

    @Test @DisplayName("Links go to the address of this server's web app")
    void links() {
        assertEquals("http://localhost:5173/verify-email?token=x", FrontendLinks.to("http://localhost:5173/", "/verify-email?token=x"));
        assertEquals("https://app.handyflow.co.za/a", FrontendLinks.to("", "/a"));
    }
}
