package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookkeeping.application.internal.BkSplitRules.Part;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkSplitRules.problem;

class BkSplitRulesTest {
    private static final UUID BANK = UUID.randomUUID(), FUEL = UUID.randomUUID(), VAT = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static List<Part> two() { return List.of(new Part(FUEL, d("100.00")), new Part(VAT, d("15.00"))); }

    @Test void partsThatAddUpAreAllowed() { assertNull(problem(d("115.00"), BANK, false, two())); }
    @Test void tenCentsOffIsNotRoundedAway() {
        String p = problem(d("115.10"), BANK, false, two());
        assertTrue(p.contains("0.10 is still unallocated"), p);
    }
    @Test void tooMuchAllocatedIsSaid() { assertTrue(problem(d("100.00"), BANK, false, two()).contains("15.00 too much")); }
    @Test void needsTwoParts() {
        assertTrue(problem(d("100.00"), BANK, false, List.of(new Part(FUEL, d("100.00")))).contains("at least two parts"));
        assertTrue(problem(d("100.00"), BANK, false, null).contains("at least two parts"));
    }
    @Test void aPartOnTheBankAccountItselfIsRefused() {
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(BANK, d("100.00")), new Part(VAT, d("15.00")))).contains("bank account itself"));
    }
    @Test void everyPartNeedsAnAccountAndAPositiveAmount() {
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(null, d("100.00")), new Part(VAT, d("15.00")))).contains("Part 1 has no account"));
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(FUEL, d("115.00")), new Part(VAT, d("0")))).contains("Part 2 needs an amount above zero"));
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(FUEL, d("125.00")), new Part(VAT, d("-10.00")))).contains("Part 2 needs an amount above zero"));
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(FUEL, null), new Part(VAT, d("15.00")))).contains("Part 1 needs an amount"));
    }
    @Test void moreThanTwoDecimalsIsRefused() {
        assertTrue(problem(d("115.00"), BANK, false, List.of(new Part(FUEL, d("100.005")), new Part(VAT, d("14.995")))).contains("more than two decimal places"));
        assertNull(problem(d("115.00"), BANK, false, List.of(new Part(FUEL, d("100.0000")), new Part(VAT, d("15")))));
    }
    @Test void aBankAccountNotTiedToTheChartIsRefused() { assertTrue(problem(d("115.00"), null, false, two()).contains("not tied")); }
    @Test void anAlreadyMatchedLineIsRefused() { assertTrue(problem(d("115.00"), BANK, true, two()).contains("already matched")); }
    @Test void capsTheNumberOfParts() {
        List<Part> many = new ArrayList<>();
        for (int i = 0; i < 21; i++) many.add(new Part(UUID.randomUUID(), d("1.00")));
        assertTrue(problem(d("21.00"), BANK, false, many).contains("at most 20"));
    }
    @Test void sameAccountTwiceIsAllowed() { assertNull(problem(d("30.00"), BANK, false, List.of(new Part(FUEL, d("10.00")), new Part(FUEL, d("20.00"))))); }
}
