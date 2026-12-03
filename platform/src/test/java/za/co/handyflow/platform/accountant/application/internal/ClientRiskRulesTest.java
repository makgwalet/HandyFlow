package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ClientRiskRulesTest {
    private static ClientRiskRules.Input in(String type, boolean fica, boolean tax, boolean addr, Set<String> docs, int expired, int overdue) {
        return new ClientRiskRules.Input(type, fica, tax, addr, docs, expired, overdue);
    }

    @Test void aCompleteIndividualIsLow() {
        var r = ClientRiskRules.assess(in("INDIVIDUAL", true, true, true, Set.of("ID_COPY"), 0, 0));
        assertEquals(0, r.score());
        assertEquals("LOW", r.suggested());
        assertTrue(r.factors().isEmpty());
    }

    @Test void aNewCompanyWithNothingOnFileIsHigh() {
        var r = ClientRiskRules.assess(in("PTY_LTD", false, false, false, Set.of(), 0, 0));
        // not complete 3 + no documents 2 + no ownership 2 + no tax ref 1 + no address 1
        assertEquals(9, r.score());
        assertEquals("HIGH", r.suggested());
    }

    @Test void thresholdsAreThreeAndSix() {
        assertEquals("LOW", ClientRiskRules.assess(in("INDIVIDUAL", true, false, true, Set.of("ID_COPY"), 0, 1)).suggested());   // 2
        assertEquals("MEDIUM", ClientRiskRules.assess(in("INDIVIDUAL", false, true, true, Set.of("ID_COPY"), 0, 0)).suggested()); // 3
        assertEquals("MEDIUM", ClientRiskRules.assess(in("INDIVIDUAL", false, true, true, Set.of("ID_COPY"), 1, 0)).suggested()); // 5
        assertEquals("HIGH", ClientRiskRules.assess(in("INDIVIDUAL", false, true, true, Set.of("ID_COPY"), 1, 3)).suggested());   // 7
    }

    @Test void aCompanyNeedsAVerifiedBeneficialOwnershipDocument() {
        assertEquals(2, ClientRiskRules.assess(in("PTY_LTD", true, true, true, Set.of("COMPANY_DOCUMENTS"), 0, 0)).score());
        assertEquals(0, ClientRiskRules.assess(in("PTY_LTD", true, true, true, Set.of("BENEFICIAL_OWNERSHIP"), 0, 0)).score());
    }

    @Test void aTrustAlsoNeedsTheDeed() {
        var r = ClientRiskRules.assess(in("TRUST", true, true, true, Set.of("BENEFICIAL_OWNERSHIP"), 0, 0));
        assertEquals(1, r.score());
        assertEquals("No verified trust deed", r.factors().get(0).text());
    }

    @Test void foreignEntitiesCarryExtraWeight() {
        assertEquals(2, ClientRiskRules.assess(in("FOREIGN", true, true, true, Set.of("BENEFICIAL_OWNERSHIP"), 0, 0)).score());
    }

    @Test void overdueDeadlinesWeighMoreFromThree() {
        assertEquals(1, ClientRiskRules.assess(in("INDIVIDUAL", true, true, true, Set.of("ID_COPY"), 0, 2)).score());
        assertEquals(2, ClientRiskRules.assess(in("INDIVIDUAL", true, true, true, Set.of("ID_COPY"), 0, 3)).score());
    }

    @Test void reviewOnlyWhenTheSuggestionIsHigherThanTheCurrentRating() {
        assertTrue(ClientRiskRules.worthReview("LOW", "HIGH"));
        assertTrue(ClientRiskRules.worthReview("MEDIUM", "HIGH"));
        assertFalse(ClientRiskRules.worthReview("HIGH", "LOW"));
        assertFalse(ClientRiskRules.worthReview("MEDIUM", "MEDIUM"));
    }

    private static ClientRiskRules.Input clean() {
        return new ClientRiskRules.Input("INDIVIDUAL", true, true, true, java.util.Set.of("ID_DOCUMENT"), 0, 0);
    }
    private static ClientRiskRules.Weights with(String key, int pts, java.util.Set<String> countries) {
        var m = new java.util.HashMap<>(ClientRiskRules.DEFAULTS.points()); m.put(key, pts);
        return new ClientRiskRules.Weights(m, 3, 6, countries);
    }

    @org.junit.jupiter.api.Test void defaultsGiveTheSameResultAsBefore() {
        var in = new ClientRiskRules.Input("TRUST", false, false, false, java.util.Set.of(), 1, 3);
        var a = ClientRiskRules.assess(in);
        var b = ClientRiskRules.assess(in, ClientRiskRules.ProfileFacts.NONE, ClientRiskRules.DEFAULTS);
        assertEquals(a.score(), b.score());
        assertEquals(a.suggested(), b.suggested());
    }
    @org.junit.jupiter.api.Test void profileFactorsDoNothingUnderDefaults() {
        var r = ClientRiskRules.assess(clean(), new ClientRiskRules.ProfileFacts(true, true, "IR"), ClientRiskRules.DEFAULTS);
        assertEquals(0, r.score());
        assertEquals("LOW", r.suggested());
        assertTrue(r.factors().isEmpty());
    }
    @org.junit.jupiter.api.Test void approvedWeightsCountForeignPep() {
        var r = ClientRiskRules.assess(clean(), new ClientRiskRules.ProfileFacts(true, false, null), with("PEP_FOREIGN", 6, java.util.Set.of()));
        assertEquals(6, r.score());
        assertEquals("HIGH", r.suggested());
    }
    @org.junit.jupiter.api.Test void highRiskCountryMatchesCaseInsensitively() {
        var w = with("HIGH_RISK_COUNTRY", 4, java.util.Set.of("IR"));
        assertEquals(4, ClientRiskRules.assess(clean(), new ClientRiskRules.ProfileFacts(false, false, " ir "), w).score());
        assertEquals(0, ClientRiskRules.assess(clean(), new ClientRiskRules.ProfileFacts(false, false, "ZA"), w).score());
        assertEquals(0, ClientRiskRules.assess(clean(), ClientRiskRules.ProfileFacts.NONE, w).score());
    }
    @org.junit.jupiter.api.Test void thresholdsComeFromTheWeights() {
        var w = new ClientRiskRules.Weights(ClientRiskRules.DEFAULTS.points(), 1, 2, java.util.Set.of());
        var in = new ClientRiskRules.Input("INDIVIDUAL", true, false, true, java.util.Set.of("ID_DOCUMENT"), 0, 0);   // no tax reference = 1 point
        assertEquals("MEDIUM", ClientRiskRules.assess(in, ClientRiskRules.ProfileFacts.NONE, w).suggested());
    }
}
