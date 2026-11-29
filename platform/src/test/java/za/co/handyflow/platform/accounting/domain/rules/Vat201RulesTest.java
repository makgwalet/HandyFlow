package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules.Boxes;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules.Entries;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules.Result;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The VAT201 boxes. Figures in the worked examples were done by hand, not by the code under test. */
class Vat201RulesTest {

    private static final BigDecimal R15 = new BigDecimal("15");

    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static void is(String expected, BigDecimal actual, String box) {
        assertTrue(n(expected).compareTo(actual) == 0, "box " + box + ": expected " + expected + " got " + actual);
    }
    private static Entries entries(String b1, String b1A, String b2, String b2A, String b3, String b5, String b7, String b10,
                                   String b12, String b14, String b14A, String b15A, String b16, String b17, String b18) {
        java.util.function.Function<String, BigDecimal> f = s -> s == null ? null : n(s);
        return new Entries(f.apply(b1), f.apply(b1A), f.apply(b2), f.apply(b2A), f.apply(b3), f.apply(b5), f.apply(b7), f.apply(b10),
                f.apply(b12), f.apply(b14), f.apply(b14A), f.apply(b15A), f.apply(b16), f.apply(b17), f.apply(b18));
    }

    @Test void aPlainReturnPutsAllOutputInBox4AndAllInputInBox15() {
        // Sales R10 000.00 + VAT R1 500.00 = R11 500.00; purchases R3 000.00 + VAT R450.00.
        Result r = Vat201Rules.build(n("1500.00"), n("450.00"), R15, Entries.empty());
        assertTrue(r.problems().isEmpty());
        Boxes b = r.boxes();
        is("1500.00", b.b4(), "4");
        is("11500.00", b.b1(), "1");        // 1 500 x 115 / 15
        is("1500.00", b.b13(), "13");
        is("450.00", b.b15(), "15");
        is("450.00", b.b19(), "19");
        is("1050.00", b.b20(), "20");
        is("0", b.b4A(), "4A");
    }

    @Test void aWorkedReturnWithEveryKindOfEntry_doneByHand() {
        // Ledger: output 1 500.00, input 450.00. 15%.
        // 1A 1 150.00 incl.          -> 4A = 1 150 x 15/115 = 150.00
        // 5 1 000.00, 7 200.00       -> 6 = 600.00, 8 = 800.00, 9 = 800 x 15% = 120.00
        // 10 230.00 incl.            -> 11 = 230 x 15/115 = 30.00
        // 12 = 10.00 (grossed up), 17 = 7.00, 18 = 3.00 (grossed up)
        // 14 = 20.00, 14A = 15.00, 15A = 5.00, 16 = 2.00
        // 4  = 1 500 + 7 + 3 - (150 + 120 + 30)            = 1 210.00
        // 13 = 1 210 + 150 + 120 + 30 + 10                 = 1 520.00
        // 15 = 450 + 10 - (20 + 15 + 5 + 2)                = 418.00
        // 19 = 20 + 15 + 418 + 5 + 2 + 7 + 3               = 470.00
        // 20 = 1 520 - 470                                  = 1 050.00   (= 1 500 - 450)
        Result r = Vat201Rules.build(n("1500.00"), n("450.00"), R15,
                entries(null, "1150.00", "800.00", "300.00", "40.00", "1000.00", "200.00", "230.00", "10.00", "20.00", "15.00", "5.00", "2.00", "7.00", "3.00"));
        assertTrue(r.problems().isEmpty(), String.valueOf(r.problems()));
        Boxes b = r.boxes();
        is("150.00", b.b4A(), "4A");
        is("600.00", b.b6(), "6");
        is("800.00", b.b8(), "8");
        is("120.00", b.b9(), "9");
        is("30.00", b.b11(), "11");
        is("1210.00", b.b4(), "4");
        is("9276.67", b.b1(), "1");         // 1 210 x 115 / 15 = 9 276.666...
        is("800.00", b.b2(), "2");
        is("300.00", b.b2A(), "2A");
        is("40.00", b.b3(), "3");
        is("1520.00", b.b13(), "13");
        is("418.00", b.b15(), "15");
        is("470.00", b.b19(), "19");
        is("1050.00", b.b20(), "20");
    }

    @Test void boxTwentyIsAlwaysOutputMinusInputInTheLedger_whateverIsEntered() {
        Random r = new Random(21);
        for (int round = 0; round < 500; round++) {
            BigDecimal out = BigDecimal.valueOf(r.nextInt(2_000_000), 2), in = BigDecimal.valueOf(r.nextInt(900_000), 2);
            java.util.function.Supplier<String> amt = () -> r.nextInt(4) == 0 ? null : BigDecimal.valueOf(r.nextInt(30_000), 2).toPlainString();
            Result res = Vat201Rules.build(out, in, R15, entries(null, amt.get(), amt.get(), amt.get(), amt.get(), amt.get(), amt.get(),
                    amt.get(), amt.get(), amt.get(), amt.get(), amt.get(), amt.get(), amt.get(), amt.get()));
            if (!res.problems().isEmpty()) continue;   // entries too big for the ledger: no return
            assertTrue(res.boxes().b20().compareTo(out.subtract(in)) == 0, "round " + round + ": " + res.boxes().b20() + " vs " + out.subtract(in));
            BigDecimal b = res.boxes().b4().add(res.boxes().b4A()).add(res.boxes().b9()).add(res.boxes().b11()).add(res.boxes().b12());
            assertTrue(b.compareTo(res.boxes().b13()) == 0, "box 13 is the sum of its parts");
            BigDecimal i = res.boxes().b14().add(res.boxes().b14A()).add(res.boxes().b15()).add(res.boxes().b15A()).add(res.boxes().b16())
                    .add(res.boxes().b17()).add(res.boxes().b18());
            assertTrue(i.compareTo(res.boxes().b19()) == 0, "box 19 is the sum of its parts");
        }
    }

    @Test void anAllocationLargerThanTheLedgerIsAProblemNotAReturn() {
        Result r = Vat201Rules.build(n("100.00"), n("50.00"), R15, entries(null, "1150.00", null, null, null, null, null, null, null, null, null, null, null, null, null));
        assertEquals(1, r.problems().size());    // 4A = 150 > 100 of output
        assertTrue(r.problems().get(0).contains("box 4 is negative") || r.problems().get(0).contains("Output VAT left for box 4"));
        r = Vat201Rules.build(n("1000.00"), n("50.00"), R15, entries(null, null, null, null, null, null, null, null, null, "60.00", null, null, null, null, null));
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).contains("box 15"));
    }

    @Test void creditNotesIssuedAreGrossedUpOnBothSidesSoThePayableDoesNotMove() {
        // Sales VAT 1 500, of which credit notes issued 300 reduced 2100 in the books, so the ledger shows 1 200.
        Result r = Vat201Rules.build(n("1200.00"), n("450.00"), R15, entries(null, null, null, null, null, null, null, null, null, null, null, null, null, null, "300.00"));
        is("1500.00", r.boxes().b4(), "4");
        is("300.00", r.boxes().b18(), "18");
        is("750.00", r.boxes().b19(), "19");   // 450 + 300
        is("750.00", r.boxes().b20(), "20");   // 1 200 - 450
    }

    @Test void aNegativeLedgerOutputWithNothingToGrossUpIsAProblem() {
        Result r = Vat201Rules.build(n("-200.00"), n("0"), R15, Entries.empty());
        assertFalse(r.problems().isEmpty());
        is("0", r.boxes().b1(), "1");
    }

    @Test void anEnteredBox1IsKeptAndALargeDifferenceFromBox4IsFlagged() {
        Result ok = Vat201Rules.build(n("1500.00"), n("0"), R15, entries("11500.00", null, null, null, null, null, null, null, null, null, null, null, null, null, null));
        is("11500.00", ok.boxes().b1(), "1");
        assertTrue(ok.warnings().isEmpty());
        Result off = Vat201Rules.build(n("1500.00"), n("0"), R15, entries("9000.00", null, null, null, null, null, null, null, null, null, null, null, null, null, null));
        is("9000.00", off.boxes().b1(), "1");
        assertEquals(1, off.warnings().size());
    }

    @Test void entriesAreWholeCentsAndNeverNegative() {
        assertNull(Vat201Rules.entryProblem(Entries.empty()));
        assertNotNull(Vat201Rules.entryProblem(entries(null, "-1", null, null, null, null, null, null, null, null, null, null, null, null, null)));
        assertNotNull(Vat201Rules.entryProblem(entries(null, null, "10.001", null, null, null, null, null, null, null, null, null, null, null, null)));
        assertNotNull(Vat201Rules.entryProblem(entries(null, null, null, null, null, null, null, null, null, null, null, null, null, null, "10000000000000")));
        Result r = Vat201Rules.build(n("100"), n("0"), R15, entries(null, "-1", null, null, null, null, null, null, null, null, null, null, null, null, null));
        assertFalse(r.problems().isEmpty());
    }

    @Test void withoutARateTheBoxesCannotBeCalculated() {
        for (BigDecimal bad : new BigDecimal[]{null, BigDecimal.ZERO}) {
            Result r = Vat201Rules.build(n("100"), n("10"), bad, Entries.empty());
            assertFalse(r.problems().isEmpty());
            is("90", r.boxes().b20(), "20");
        }
    }

    @Test void vatInAValueRoundsHalfUpToTheCent() {
        // 0.30 x 15/115 = 0.039130... -> 0.04 ; 0.10 x 15/115 = 0.01304 -> 0.01 ; 1.00 x 15/115 = 0.130434 -> 0.13
        is("0.04", Vat201Rules.vatIn(n("0.30"), R15), "vatIn");
        is("0.01", Vat201Rules.vatIn(n("0.10"), R15), "vatIn");
        is("0.13", Vat201Rules.vatIn(n("1.00"), R15), "vatIn");
        is("0.08", Vat201Rules.vatOn(n("0.50"), R15), "vatOn");  // 0.075 -> 0.08
    }
}
