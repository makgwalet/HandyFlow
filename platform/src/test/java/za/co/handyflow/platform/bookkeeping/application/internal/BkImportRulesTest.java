package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookkeeping.application.internal.BkImportRules.Key;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BkImportRulesTest {
    private static final LocalDate D = LocalDate.of(2026, 3, 3);
    private static Key k(String amt, String type, String desc) { return new Key(D, new BigDecimal(amt), type, desc); }

    @Test void twoRealPaymentsInOneFileBothComeIn() {
        boolean[] keep = BkImportRules.keep(List.of(k("5000", "DEBIT", "Rent"), k("5000", "DEBIT", "Rent")), x -> 0);
        assertEquals(java.util.Arrays.toString(new boolean[]{true, true}), java.util.Arrays.toString(keep));
    }
    @Test void reimportingAFileAddsNothing() {
        List<Key> file = List.of(k("5000", "DEBIT", "Rent"), k("5000", "DEBIT", "Rent"), k("10", "CREDIT", "Interest"));
        boolean[] keep = BkImportRules.keep(file, x -> x.description().equals("Rent") ? 2 : 1);
        assertEquals(java.util.Arrays.toString(new boolean[]{false, false, false}), java.util.Arrays.toString(keep));
    }
    @Test void overlappingFileAddsOnlyTheExtraLine() {
        boolean[] keep = BkImportRules.keep(List.of(k("5000", "DEBIT", "Rent"), k("5000", "DEBIT", "Rent")), x -> 1);
        assertEquals(java.util.Arrays.toString(new boolean[]{false, true}), java.util.Arrays.toString(keep));
    }
    @Test void moneyInAndOutAreDifferentLines() {
        boolean[] keep = BkImportRules.keep(List.of(k("100", "CREDIT", "Refund")), x -> x.type().equals("DEBIT") ? 1 : 0);
        assertEquals(java.util.Arrays.toString(new boolean[]{true}), java.util.Arrays.toString(keep));
    }
    @Test void amountScaleAndSpacesDoNotMatter() {
        assertEquals(k("5000", "DEBIT", "Rent "), k("5000.00", "DEBIT", "Rent"));
    }
}
