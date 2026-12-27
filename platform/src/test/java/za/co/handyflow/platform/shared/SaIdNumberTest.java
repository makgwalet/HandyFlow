package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaIdNumberTest {
    @Test void aRealOneHasABirthdayAndTheRightLastDigit() {
        assertTrue(SaIdNumber.is("8001015009087"));
        assertTrue(SaIdNumber.is("800101 5009 087"));
        assertFalse(SaIdNumber.is("8001015009088"));
        assertFalse(SaIdNumber.is("8013015009087"));
        assertFalse(SaIdNumber.is("800101500908"));
        assertFalse(SaIdNumber.is(null));
    }

    @Test void onlyTheNumberIsReplaced() { assertEquals("Ms X, #, born 1980", SaIdNumber.replaceIn("Ms X, 8001015009087, born 1980", "#")); }
}
