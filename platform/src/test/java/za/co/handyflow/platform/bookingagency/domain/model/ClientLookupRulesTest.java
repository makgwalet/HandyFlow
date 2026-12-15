package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.ClientLookupRules.Candidate;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientLookupRulesTest {

    private static Candidate c(String name, String contact, String phone, String line) { return new Candidate(UUID.randomUUID(), name, contact, phone, line); }

    private final Candidate glow = c("Glow Salon", "Lerato", "082 555 1234", "011 555 0100");
    private final Candidate glowing = c("Bright and Glowing Spa", "Sipho", null, null);
    private final Candidate plumb = c("Plumb Perfect", "Glow Mokoena", "+27 71 000 2222", "010 000 3333");

    @Test void numbersMatchOnTheLastNineDigitsWhateverTheFormat() {
        assertEquals("825551234", ClientLookupRules.tail("+27 82 555 1234"));
        assertEquals("825551234", ClientLookupRules.tail("(082) 555-1234"));
        assertEquals("12", ClientLookupRules.tail("12"));
        assertEquals("", ClientLookupRules.tail(null));
    }

    @Test void theDialledNumberRanksAboveTheContactsOwnPhone() {
        var both = c("Other", "x", "011 555 0100", "087 000 0000");
        var found = ClientLookupRules.rank("+27 11 555 0100", List.of(both, glow), 10);
        assertEquals(2, found.size());
        assertEquals("Glow Salon", found.get(0).client().tradingName());
        assertEquals("Number we answer for", found.get(0).matchedOn());
        assertEquals("Contact's phone", found.get(1).matchedOn());
    }

    @Test void aNumberNeverMatchesAName() {
        assertTrue(ClientLookupRules.looksLikeNumber("082 555 1234"));
        assertFalse(ClientLookupRules.looksLikeNumber("Glow 2"));
        assertFalse(ClientLookupRules.looksLikeNumber("123"));
        assertEquals(0, ClientLookupRules.rank("0825551299", List.of(glow, glowing, plumb), 10).size());
    }

    @Test void namesStartingWithTheTextComeFirstThenContainingThenContact() {
        var found = ClientLookupRules.rank("glow", List.of(plumb, glowing, glow), 10);
        assertEquals(List.of("Glow Salon", "Bright and Glowing Spa", "Plumb Perfect"), found.stream().map(m -> m.client().tradingName()).toList());
        assertEquals("Contact", found.get(2).matchedOn());
    }

    @Test void tooShortTextAndNothingFoundGiveNothing() {
        assertEquals(0, ClientLookupRules.rank("g", List.of(glow), 10).size());
        assertEquals(0, ClientLookupRules.rank(null, List.of(glow), 10).size());
        assertEquals(0, ClientLookupRules.rank("zzz", List.of(glow), 10).size());
    }

    @Test void theLimitIsApplied() {
        var many = new java.util.ArrayList<Candidate>();
        for (int i = 0; i < 15; i++) many.add(c("Glow " + (char) ('A' + i), null, null, null));
        assertEquals(10, ClientLookupRules.rank("glow", many, 10).size());
    }
}
