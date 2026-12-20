package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class FuelBookAtTest {
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void dipTakenBeforeMorningDispatchesIsComparedWithTheEarlierBook() {
        // Level now 8,000. Since the 06:00 dip, 1,500 L went out (movements after = -1,500), so the book at 06:00 was 9,500.
        assertEquals(0, d("9500").compareTo(FuelBookAt.at(d("8000"), d("20000"), Instant.parse("2026-12-06T06:00:00Z"), NOW, d("-1500"))));
    }

    @Test
    void aDeliveryAfterTheDipIsTakenOffToo() {
        // Level now 12,000; 5,000 L arrived after the dip, so the book was 7,000.
        assertEquals(0, d("7000").compareTo(FuelBookAt.at(d("12000"), d("20000"), Instant.parse("2026-12-06T06:00:00Z"), NOW, d("5000"))));
    }

    @Test
    void aReadingFromJustNowUsesTheCurrentLevel() {
        assertEquals(0, d("8000").compareTo(FuelBookAt.at(d("8000"), d("20000"), NOW.minusSeconds(30), NOW, d("-100"))));
        assertFalse(FuelBookAt.needsLookup(NOW.minusSeconds(30), NOW));
    }

    @Test
    void aFutureOrMissingTimeUsesTheCurrentLevel() {
        assertEquals(0, d("8000").compareTo(FuelBookAt.at(d("8000"), d("20000"), NOW.plusSeconds(3600), NOW, d("-100"))));
        assertEquals(0, d("8000").compareTo(FuelBookAt.at(d("8000"), d("20000"), null, NOW, d("-100"))));
    }

    @Test
    void aLedgerThatDoesNotExplainTheLevelFallsBackToTheCurrentLevel() {
        // Would give a negative book, or one above capacity.
        assertEquals(0, d("1000").compareTo(FuelBookAt.at(d("1000"), d("20000"), Instant.parse("2026-12-06T06:00:00Z"), NOW, d("2500"))));
        assertEquals(0, d("19000").compareTo(FuelBookAt.at(d("19000"), d("20000"), Instant.parse("2026-12-06T06:00:00Z"), NOW, d("-3000"))));
    }

    @Test
    void noMovementsAfterMeansTheBookIsUnchanged() {
        assertEquals(0, d("8000").compareTo(FuelBookAt.at(d("8000"), d("20000"), Instant.parse("2026-12-06T06:00:00Z"), NOW, BigDecimal.ZERO)));
    }
}
