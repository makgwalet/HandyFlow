package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.CreditMirrorRules.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CreditMirrorRulesTest {
    private static BigDecimal n(String s) { return new BigDecimal(s); }
    final UUID ar = UUID.randomUUID(), rev1 = UUID.randomUUID(), rev2 = UUID.randomUUID(), vat = UUID.randomUUID();

    // invoice posted: Dr AR 1150, Cr revenue1 600, Cr revenue2 400, Cr VAT 150
    List<Posted> issue() {
        return List.of(new Posted(ar, n("1150.00"), null), new Posted(rev1, null, n("600.00")), new Posted(rev2, null, n("400.00")), new Posted(vat, null, n("150.00")));
    }
    static BigDecimal sum(List<Out> l, boolean debit) {
        return l.stream().map(o -> debit ? o.debit() : o.credit()).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    static BigDecimal debitTo(Result r, UUID a) { return r.lines().stream().filter(o -> a.equals(o.accountId()) && o.debit() != null).map(Out::debit).findFirst().orElse(null); }

    @Test void aFullCreditMirrorsTheIssueJournalExactly() {
        var r = CreditMirrorRules.mirror(issue(), vat, n("1000.00"), n("150.00"), n("1150.00"));
        assertTrue(r.ok());
        assertEquals(n("600.00"), debitTo(r, rev1));
        assertEquals(n("400.00"), debitTo(r, rev2));
        assertEquals(n("150.00"), debitTo(r, vat));
        assertEquals(n("1150.00"), r.lines().stream().filter(o -> o.kind() == Kind.RECEIVABLE).findFirst().get().credit());
    }

    @Test void aPartCreditIsSharedOverThePostedRevenueAccountsAndBalances() {
        var r = CreditMirrorRules.mirror(issue(), vat, n("100.00"), n("15.00"), n("115.00"));
        assertTrue(r.ok());
        assertEquals(n("60.00"), debitTo(r, rev1));
        assertEquals(n("40.00"), debitTo(r, rev2));
        assertEquals(n("15.00"), debitTo(r, vat));
        assertEquals(0, sum(r.lines(), true).compareTo(sum(r.lines(), false)));
    }

    @Test void oddCentsAreSharedSoTheTotalIsExact() {
        var r = CreditMirrorRules.mirror(issue(), vat, n("0.01"), n("0.00"), n("0.01"));
        assertTrue(r.ok());
        assertEquals(0, n("0.01").compareTo(sum(r.lines(), true)));
        assertEquals(1L, r.lines().stream().filter(o -> o.kind() == Kind.REVENUE).count());
    }

    @Test void aCreditOnAnInvoicePostedWithoutVatCannotCarryVat() {
        var noVat = List.of(new Posted(ar, n("1000.00"), null), new Posted(rev1, null, n("1000.00")));
        assertTrue(CreditMirrorRules.mirror(noVat, vat, n("100.00"), n("15.00"), n("115.00")).problem().contains("without VAT"));
        assertTrue(CreditMirrorRules.mirror(noVat, vat, n("100.00"), n("0.00"), n("100.00")).ok());
    }

    @Test void aCreditLargerThanWhatWasPostedIsRefused() {
        assertTrue(CreditMirrorRules.mirror(issue(), vat, n("1000.01"), n("0.00"), n("1000.01")).problem().contains("more than the revenue"));
        assertTrue(CreditMirrorRules.mirror(issue(), vat, n("100.00"), n("150.01"), n("250.01")).problem().contains("more than the VAT"));
    }

    @Test void nothingIsGuessedWhenTheOriginalCannotBeRead() {
        assertNotNull(CreditMirrorRules.mirror(List.of(), vat, n("1"), n("0"), n("1")).problem());
        assertNotNull(CreditMirrorRules.mirror(null, vat, n("1"), n("0"), n("1")).problem());
        var bad = List.of(new Posted(ar, n("1000.00"), null), new Posted(rev1, null, n("900.00")));
        assertTrue(CreditMirrorRules.mirror(bad, vat, n("10"), n("0"), n("10")).problem().contains("does not balance"));
        assertTrue(CreditMirrorRules.mirror(List.of(new Posted(rev1, null, n("5.00"))), vat, n("1"), n("0"), n("1")).problem().contains("no receivable"));
    }

    @Test void aCreditWhoseTotalIsNotItsPartsIsRefused() {
        assertTrue(CreditMirrorRules.mirror(issue(), vat, n("100.00"), n("15.00"), n("120.00")).problem().contains("do not add up"));
    }
}
