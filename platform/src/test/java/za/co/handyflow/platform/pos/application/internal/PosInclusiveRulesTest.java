package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosInclusiveRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void aShelfPriceSplitsIntoNetAndVatThatAddBackToThePrice() {
        var s = PosInclusiveRules.split(d("115.00"), d("15"));
        assertThat(s.net()).isEqualByComparingTo("100.00");
        assertThat(s.vat()).isEqualByComparingTo("15.00");
        var odd = PosInclusiveRules.split(d("10.00"), d("15"));
        assertThat(odd.net()).isEqualByComparingTo("8.70");
        assertThat(odd.vat()).isEqualByComparingTo("1.30");
        var cents = PosInclusiveRules.split(d("99.99"), d("15"));
        assertThat(cents.net()).isEqualByComparingTo("86.95");
        assertThat(cents.vat()).isEqualByComparingTo("13.04");
    }

    @Test void everySplitAddsToTheGrossToTheCent() {
        for (int c = 1; c <= 20000; c += 37) {
            BigDecimal gross = new BigDecimal(c).movePointLeft(2);
            var s = PosInclusiveRules.split(gross, d("15"));
            assertThat(s.net().add(s.vat())).isEqualByComparingTo(gross);
        }
    }

    @Test void aZeroRatedOrExemptLineHasNoVat() {
        var s = PosInclusiveRules.split(d("50.00"), d("0"));
        assertThat(s.vat()).isEqualByComparingTo("0");
        assertThat(s.net()).isEqualByComparingTo("50.00");
    }

    @Test void aLineDiscountComesOffTheShelfPriceBeforeTheSplit() {
        var l = PosInclusiveRules.line(d("115.00"), d("1"), d("10"), d("15"));
        assertThat(l.discountAmount()).isEqualByComparingTo("11.50");
        assertThat(l.gross()).isEqualByComparingTo("103.50");
        assertThat(l.net()).isEqualByComparingTo("90.00");
        assertThat(l.vat()).isEqualByComparingTo("13.50");
    }

    @Test void aSaleDiscountIsSharedAndTheCustomerPaysTheShelfTotalLessIt() {
        var p = PosInclusiveRules.priceWithSaleDiscount(List.of(d("115.00"), d("57.50")), List.of(d("15"), d("15")), d("17.25"));
        assertThat(p.total()).isEqualByComparingTo("155.25");
        assertThat(p.vat()).isEqualByComparingTo("20.25");
    }

    @Test void returningTheWholeLineReturnsExactlyWhatWasCharged() {
        var sold = PosInclusiveRules.line(d("10.00"), d("3"), null, d("15"));   // gross 30.00
        var r = PosInclusiveRules.refund(sold.gross(), sold.vat(), d("3"), d("3"));
        assertThat(r.gross()).isEqualByComparingTo(sold.gross());
        assertThat(r.vat()).isEqualByComparingTo(sold.vat());
    }

    @Test void aPartRefundIsTakenFromTheSoldAmountsNotRecomputed() {
        var sold = PosInclusiveRules.line(d("10.00"), d("3"), null, d("15"));
        var one = PosInclusiveRules.refund(sold.gross(), sold.vat(), d("3"), d("1"));
        assertThat(one.gross()).isEqualByComparingTo("10.00");
        assertThat(one.net().add(one.vat())).isEqualByComparingTo(one.gross());
        assertThat(PosInclusiveRules.refund(sold.gross(), sold.vat(), d("3"), d("0")).gross()).isEqualByComparingTo("0");
    }

    @Test void aRefundLineTakesItsShareOfTheSoldDiscountAndAllOfItWhenWhole() {
        var sold = PosInclusiveRules.line(d("10.00"), d("4"), d("10"), d("15"));   // base 40.00, discount 4.00, gross 36.00
        var whole = PosInclusiveRules.refundLine(sold.gross(), sold.vat(), sold.discountAmount(), d("4"), d("4"));
        assertThat(whole.gross()).isEqualByComparingTo(sold.gross());
        assertThat(whole.vat()).isEqualByComparingTo(sold.vat());
        assertThat(whole.discount()).isEqualByComparingTo("4.00");
        var half = PosInclusiveRules.refundLine(sold.gross(), sold.vat(), sold.discountAmount(), d("4"), d("2"));
        assertThat(half.gross()).isEqualByComparingTo("18.00");
        assertThat(half.discount()).isEqualByComparingTo("2.00");
    }

    @Test void theLastPartOfALineTakesWhatIsLeftSoThePartsAddToTheChargedAmount() {
        var sold = PosInclusiveRules.line(d("3.34"), d("3"), null, d("15"));   // gross 10.02
        BigDecimal g = BigDecimal.ZERO, v = BigDecimal.ZERO, q = BigDecimal.ZERO;
        for (int part = 1; part <= 3; part++) {
            var r = PosInclusiveRules.refundLineAfterEarlier(sold.gross(), sold.vat(), sold.discountAmount(), d("3"), d("1"), q, g, v);
            g = g.add(r.gross()); v = v.add(r.vat()); q = q.add(d("1"));
        }
        assertThat(g).isEqualByComparingTo(sold.gross());
        assertThat(v).isEqualByComparingTo(sold.vat());
    }

    @Test void aPartThatDoesNotCompleteTheLineIsTheNormalShare() {
        var sold = PosInclusiveRules.line(d("10.00"), d("3"), null, d("15"));
        var r = PosInclusiveRules.refundLineAfterEarlier(sold.gross(), sold.vat(), sold.discountAmount(), d("3"), d("1"), d("1"), d("10.00"), d("1.30"));
        assertThat(r.gross()).isEqualByComparingTo("10.00");
    }
}
