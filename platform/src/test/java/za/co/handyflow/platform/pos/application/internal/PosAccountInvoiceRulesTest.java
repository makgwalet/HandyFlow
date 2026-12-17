package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosAccountInvoiceRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static PosAccountInvoiceRules.SaleLine excl(String name, String qty, String price, String disc, String rate, String vat, String total) {
        return new PosAccountInvoiceRules.SaleLine(name, d(qty), d(price), d(disc), d(rate), d(vat), d(total), false);
    }

    @Test void anExclusiveLineKeepsItsQuantityAndUnitPrice() {
        var plan = PosAccountInvoiceRules.plan(List.of(excl("Mug", "2", "10.00", "0", "15", "3.00", "23.00")), d("23.00"));
        assertThat(plan.ok()).isTrue();
        assertThat(plan.lines()).singleElement().satisfies(l -> {
            assertThat(l.quantity()).isEqualByComparingTo("2");
            assertThat(l.unitNet()).isEqualByComparingTo("10.00");
            assertThat(l.vatRate()).isEqualByComparingTo("15");
        });
    }

    @Test void aLineDiscountComesOffTheNet() {
        var plan = PosAccountInvoiceRules.plan(List.of(excl("Mug", "2", "10.00", "5.00", "15", "2.25", "17.25")), d("17.25"));
        assertThat(plan.ok()).isTrue();
        assertThat(plan.lines().get(0).unitNet().multiply(plan.lines().get(0).quantity())).isEqualByComparingTo("15.00");
    }

    @Test void aNetThatIsNotWholeCentsPerUnitGoesInAsOneLineSoNothingDrifts() {
        // 3 x 10.00 less a 1.00 discount is 29.00; 9.67 each would make 29.01.
        var plan = PosAccountInvoiceRules.plan(List.of(excl("Rope", "3", "10.00", "1.00", "15", "4.35", "33.35")), d("33.35"));
        assertThat(plan.ok()).isTrue();
        assertThat(plan.lines()).singleElement().satisfies(l -> {
            assertThat(l.quantity()).isEqualByComparingTo("1");
            assertThat(l.unitNet()).isEqualByComparingTo("29.00");
            assertThat(l.description()).contains("3 units");
        });
    }

    @Test void anInclusiveLineUsesTheTotalLessItsVat() {
        var line = new PosAccountInvoiceRules.SaleLine("Bread", d("1"), d("23.00"), d("0"), d("15"), d("3.00"), d("23.00"), true);
        var plan = PosAccountInvoiceRules.plan(List.of(line), d("23.00"));
        assertThat(plan.ok()).isTrue();
        assertThat(plan.lines().get(0).unitNet()).isEqualByComparingTo("20.00");
    }

    @Test void linesThatDoNotAddUpToTheSaleGiveNoPlan() {
        var plan = PosAccountInvoiceRules.plan(List.of(excl("Mug", "1", "100.00", "0", "15", "15.00", "115.00")), d("103.50"));
        assertThat(plan.ok()).isFalse();
        assertThat(plan.problem()).isEqualTo(PosAccountInvoiceRules.SALE_WIDE_DISCOUNT);
        assertThat(plan.lines()).isEmpty();
    }

    @Test void noLinesGiveNoPlan() {
        assertThat(PosAccountInvoiceRules.plan(List.of(), d("0")).ok()).isFalse();
    }

    @Test void onlyACompletedWholeAccountSaleWithACustomerIsEligible() {
        assertThat(PosAccountInvoiceRules.eligible("ACCOUNT", "COMPLETED", false, true)).isTrue();
        assertThat(PosAccountInvoiceRules.eligible("CASH", "COMPLETED", false, true)).isFalse();
        assertThat(PosAccountInvoiceRules.eligible("SPLIT", "COMPLETED", false, true)).isFalse();
        assertThat(PosAccountInvoiceRules.eligible("ACCOUNT", "REFUNDED", false, true)).isFalse();
        assertThat(PosAccountInvoiceRules.eligible("ACCOUNT", "VOIDED", false, true)).isFalse();
        assertThat(PosAccountInvoiceRules.eligible("ACCOUNT", "COMPLETED", true, true)).isFalse();
        assertThat(PosAccountInvoiceRules.eligible("ACCOUNT", "COMPLETED", false, false)).isFalse();
    }

    @Test void aDifferingDraftTotalLeavesANoteAndAnEqualOneDoesNot() {
        assertThat(PosAccountInvoiceRules.totalNote(d("23.01"), d("23.00"))).contains("23.01").contains("23.00");
        assertThat(PosAccountInvoiceRules.totalNote(d("23.00"), d("23.0"))).isNull();
        assertThat(PosAccountInvoiceRules.totalNote(null, d("23.00"))).isNull();
    }

    @org.junit.jupiter.api.Test void owingIsTotalLessPaidLessCreditedNeverBelowZeroAndNullsCountAsZero() {
        org.assertj.core.api.Assertions.assertThat(PosAccountInvoiceRules.owing(new java.math.BigDecimal("23.00"), new java.math.BigDecimal("10.00"), new java.math.BigDecimal("3.00"))).isEqualByComparingTo("10.00");
        org.assertj.core.api.Assertions.assertThat(PosAccountInvoiceRules.owing(new java.math.BigDecimal("23.00"), null, null)).isEqualByComparingTo("23.00");
        org.assertj.core.api.Assertions.assertThat(PosAccountInvoiceRules.owing(new java.math.BigDecimal("23.00"), new java.math.BigDecimal("30.00"), null)).isEqualByComparingTo("0");
        org.assertj.core.api.Assertions.assertThat(PosAccountInvoiceRules.owing(null, null, null)).isEqualByComparingTo("0");
    }
}
