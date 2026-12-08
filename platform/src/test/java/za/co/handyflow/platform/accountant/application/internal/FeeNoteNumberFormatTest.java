package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeeNoteNumberFormatTest {
    @Test void padsToFiveDigits() { assertEquals("FN-2026-00001", FeeNoteNumberGenerator.format(2026, 1)); }
    @Test void usesTheGivenYear() { assertEquals("FN-2027-00120", FeeNoteNumberGenerator.format(2027, 120)); }
}
