package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosTenderRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test
    void withoutCodesEverythingStaysInCash() {
        var s = PosTenderRules.split(b("100"), false, b("60"), b("30"), false, false);
        assertThat(s.cash()).isEqualByComparingTo("100");
        assertThat(s.card()).isEqualByComparingTo("0");
        assertThat(s.eft()).isEqualByComparingTo("0");
    }

    @Test
    void cardAndEftGoToTheirOwnAccountsAndCashIsTheRest() {
        var s = PosTenderRules.split(b("100"), false, b("60"), b("30"), true, true);
        assertThat(s.card()).isEqualByComparingTo("60");
        assertThat(s.eft()).isEqualByComparingTo("30");
        assertThat(s.cash()).isEqualByComparingTo("10");
    }

    @Test
    void aTenderCanNeverTakeMoreThanTheTotal() {
        var s = PosTenderRules.split(b("50"), false, b("80"), b("40"), true, true);
        assertThat(s.card()).isEqualByComparingTo("50");
        assertThat(s.eft()).isEqualByComparingTo("0");
        assertThat(s.cash()).isEqualByComparingTo("0");
    }

    @Test
    void aTenderPointingTheWrongWayStaysInCash() {
        var s = PosTenderRules.split(b("100"), false, b("-20"), null, true, true);
        assertThat(s.card()).isEqualByComparingTo("0");
        assertThat(s.cash()).isEqualByComparingTo("100");
    }

    @Test
    void aReversedJournalSplitsTheRefundedTenders() {
        var s = PosTenderRules.split(b("100"), true, b("-70"), b("10"), true, true);
        assertThat(s.card()).isEqualByComparingTo("70");
        assertThat(s.eft()).isEqualByComparingTo("0");
        assertThat(s.cash()).isEqualByComparingTo("30");
    }
}
