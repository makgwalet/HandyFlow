package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Names and numbers of people never go to an outside AI provider. */
class PersonScrubberTest {

    private static String clean(String text, String... people) { return PersonScrubber.clean(text, List.of(people)).text(); }

    @Test @DisplayName("The person's name goes, whole, turned round and in parts, whatever the capitals")
    void names() {
        for (String t : List.of("Results of Zanele Dube", "DUBE, ZANELE", "Dube Zanele", "zanele was seen", "Mrs Dube")) {
            String c = clean(t, "Zanele Dube").toLowerCase();
            assertFalse(c.contains("zanele") || c.contains("dube"), c);
        }
        assertEquals("Dubestein stays", clean("Dubestein stays", "Zanele Dube"));
    }

    @Test @DisplayName("Numbers, addresses and filled-in name fields go also when nobody named them")
    void unnamed() {
        String c = clean("Patient: Jan Smit\nID 8001015009087 tel 082 123 4567 mail jan@example.com\n{\"patientName\":\"Jan Smit\",\"hba1c\":7.1}");
        assertFalse(c.contains("Smit") || c.contains("8001015009087") || c.contains("4567") || c.contains("example.com"), c);
        assertTrue(c.contains("7.1"), c);
    }

    @Test @DisplayName("The medical values stay as they are")
    void values() { assertEquals("HbA1c 7.1 %, white cells 11.2, creatinine 88", clean("HbA1c 7.1 %, white cells 11.2, creatinine 88", "Betty White")); }

    @Test void itCounts() { assertEquals(2, PersonScrubber.clean("Zanele Dube, zanele@example.com", List.of("Zanele Dube")).removed()); }
}
