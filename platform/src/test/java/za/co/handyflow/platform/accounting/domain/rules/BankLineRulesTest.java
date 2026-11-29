package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.BankLineRules.Line;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Statement line rules and journal numbers (audit section 2). */
class BankLineRulesTest {

    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static void same(String expected, BigDecimal actual, String what) {
        assertTrue(n(expected).compareTo(actual) == 0, what + ": expected " + expected + " got " + actual);
    }
    private static LocalDate d(int m, int day) { return LocalDate.of(2026, m, day); }

    // ── the type ────────────────────────────────────────────────────────────────

    @Test void onlyCreditAndDebitAreAccepted_anythingElseIsRefusedNotBookedAsMoneyOut() {
        assertNull(BankLineRules.addProblem("CREDIT", n("10.00")));
        assertNull(BankLineRules.addProblem("DEBIT", n("10.00")));
        assertNull(BankLineRules.addProblem(" credit ", n("10.00")), "case and spacing do not matter");
        for (String bad : new String[]{null, "", "  ", "CREDITS", "IN", "OUT", "C", "WITHDRAWAL"})
            assertNotNull(BankLineRules.addProblem(bad, n("10.00")), "type " + bad);
    }

    @Test void theTypeIsStoredInItsOneSpelling() {
        assertEquals("CREDIT", BankLineRules.normaliseType("credit"));
        assertEquals("DEBIT", BankLineRules.normaliseType(" Debit "));
        assertNull(BankLineRules.normaliseType("transfer"));
    }

    // ── the amount ──────────────────────────────────────────────────────────────

    @Test void anAmountIsPositiveWholeCentsAndFitsTheColumn() {
        assertNull(BankLineRules.amountProblem(n("0.01")));
        assertNull(BankLineRules.amountProblem(n("100")));
        assertNull(BankLineRules.amountProblem(n("100.10")));
        assertNull(BankLineRules.amountProblem(n("100.100")), "trailing zeros are not extra decimals");
        assertNull(BankLineRules.amountProblem(n("9999999999999.99")));
        assertNotNull(BankLineRules.amountProblem(null));
        assertNotNull(BankLineRules.amountProblem(BigDecimal.ZERO));
        assertNotNull(BankLineRules.amountProblem(n("-5.00")));
        assertNotNull(BankLineRules.amountProblem(n("10.001")), "three decimals would be rounded by the database");
        assertNotNull(BankLineRules.amountProblem(n("10000000000000.00")), "one digit too many for NUMERIC(15,2)");
    }

    @Test void signedMoneyInIsPositiveAndMoneyOutIsNegative() {
        same("25.00", BankLineRules.signed("CREDIT", n("25.00")), "credit");
        same("-25.00", BankLineRules.signed("DEBIT", n("25.00")), "debit");
        same("-25.00", BankLineRules.signed("debit", n("25.00")), "debit in lower case");
    }

    // ── the running balance ─────────────────────────────────────────────────────

    private static Line line(UUID id, LocalDate date, long order, String type, String amount) {
        return new Line(id, date, order, type, n(amount));
    }

    @Test void aBackDatedLineSitsWhereTheBankPutItAndNoLaterBalanceIsWrong() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        // Entered in this order: 10 Oct +500, 20 Oct -200, then (late) 5 Oct +100.
        List<Line> lines = List.of(line(a, d(10, 10), 1, "CREDIT", "500.00"), line(b, d(10, 20), 2, "DEBIT", "200.00"),
                line(c, d(10, 5), 3, "CREDIT", "100.00"));
        Map<UUID, BigDecimal> bal = BankLineRules.runningBalances(n("1000.00"), lines);
        same("1100.00", bal.get(c), "5 Oct, first by date");
        same("1600.00", bal.get(a), "10 Oct");
        same("1400.00", bal.get(b), "20 Oct is last, so it carries the closing balance");
        same("1400.00", BankLineRules.closing(n("1000.00"), lines), "closing");
    }

    @Test void linesOnTheSameDateFollowTheOrderTheyWereEntered() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        List<Line> lines = List.of(line(c, d(3, 1), 3, "DEBIT", "30.00"), line(a, d(3, 1), 1, "CREDIT", "10.00"),
                line(b, d(3, 1), 2, "CREDIT", "20.00"));
        Map<UUID, BigDecimal> bal = BankLineRules.runningBalances(BigDecimal.ZERO, lines);
        same("10.00", bal.get(a), "first entered");
        same("30.00", bal.get(b), "second");
        same("0.00", bal.get(c), "third");
    }

    @Test void theLastBalanceIsAlwaysTheClosingBalance_whateverTheOrderOfEntry() {
        Random r = new Random(7);
        for (int round = 0; round < 200; round++) {
            List<Line> lines = new ArrayList<>();
            int count = 1 + r.nextInt(30);
            for (int i = 0; i < count; i++)
                lines.add(line(UUID.randomUUID(), d(1 + r.nextInt(12), 1 + r.nextInt(28)), i, r.nextBoolean() ? "CREDIT" : "DEBIT",
                        (1 + r.nextInt(100000)) / 100 + "." + String.format("%02d", r.nextInt(100))));
            BigDecimal opening = n(String.valueOf(r.nextInt(5000)));
            Map<UUID, BigDecimal> bal = BankLineRules.runningBalances(opening, lines);
            Line last = lines.stream().max(Comparator.comparing(Line::date).thenComparingLong(Line::order)).get();
            assertTrue(bal.get(last.id()).compareTo(BankLineRules.closing(opening, lines)) == 0, "round " + round);
            assertEquals(count, bal.size());
        }
    }

    // ── deleting a wrongly imported line ────────────────────────────────────────

    @Test void anUnmatchedLineMayBeDeleted() {
        assertNull(BankLineRules.deleteProblem(false, null, false, d(10, 5), null));
        assertNull(BankLineRules.deleteProblem(false, null, false, d(10, 5), d(9, 30)), "after the signed-off date");
    }

    @Test void aMatchedLineMustBeUnmatchedFirst() {
        String p = BankLineRules.deleteProblem(true, "MATCHED", false, d(10, 5), null);
        assertNotNull(p);
        assertTrue(p.contains("Un-match"));
    }

    @Test void aLineBookedByANewJournalNeedsThatJournalReversedFirst() {
        for (String kind : new String[]{"NEW_JOURNAL", "RULE"}) {
            String p = BankLineRules.deleteProblem(true, kind, false, d(10, 5), null);
            assertNotNull(p, kind);
            assertTrue(p.contains("Reverse that journal"), kind);
            assertNull(BankLineRules.deleteProblem(true, kind, true, d(10, 5), null), kind + " once the journal is reversed");
        }
    }

    @Test void aSignedOffPeriodIsNeverTouched_reversedJournalOrNot() {
        for (boolean reversed : new boolean[]{false, true}) {
            assertNotNull(BankLineRules.deleteProblem(false, null, reversed, d(9, 30), d(9, 30)), "on the sign-off date");
            assertNotNull(BankLineRules.deleteProblem(true, "NEW_JOURNAL", reversed, d(9, 1), d(9, 30)), "before it");
        }
    }

    // ── journal numbers ─────────────────────────────────────────────────────────

    @Test void aJournalNumberBelongsToTheYearOfItsOwnDate() {
        assertEquals(2025, JournalNumberRules.yearOf(LocalDate.of(2025, 12, 31)));
        assertEquals("JE-2025-00042", JournalNumberRules.format(JournalNumberRules.yearOf(LocalDate.of(2025, 12, 31)), 42));
        assertEquals("JE-2026-00001", JournalNumberRules.format(2026, 1));
        assertEquals("JE-2026-123456", JournalNumberRules.format(2026, 123456), "grows past five digits rather than failing");
    }

    @Test void aJournalWithoutADateCannotBeNumbered() {
        boolean refused = false;
        try { JournalNumberRules.yearOf(null); } catch (IllegalArgumentException e) { refused = true; }
        assertTrue(refused);
        refused = false;
        try { JournalNumberRules.format(2026, 0); } catch (IllegalArgumentException e) { refused = true; }
        assertTrue(refused);
    }
}
