package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T3: the totals rule moved out of processSale. These numbers are what the sale produced before the move. */
class PosPricingRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static PosTransactionItem line(String qty, String price, String vatRate, String discPct) {
        return PosTransactionItem.create(null, java.util.UUID.randomUUID(), null, "x", null, d(qty), d(price), d(vatRate), d(discPct));
    }

    @Test void aPlainCartIsNetPlusVat() {
        var t = PosPricingRules.totals(List.of(line("2", "50.00", "15", "0")), null);
        assertThat(t.subtotal()).isEqualByComparingTo("100.00");
        assertThat(t.vat()).isEqualByComparingTo("15.00");
        assertThat(t.discount()).isEqualByComparingTo("0");
        assertThat(t.total()).isEqualByComparingTo("115.00");
    }

    @Test void aLineDiscountComesOffBeforeVat() {
        var t = PosPricingRules.totals(List.of(line("1", "100.00", "15", "10")), null);
        assertThat(t.discount()).isEqualByComparingTo("10.00");
        assertThat(t.vat()).isEqualByComparingTo("13.50");
        assertThat(t.total()).isEqualByComparingTo("103.50");
    }

    @Test void aSaleDiscountReducesVatToo() {
        var t = PosPricingRules.totals(List.of(line("1", "100.00", "15", "0")), d("10"));
        assertThat(t.saleDiscount()).isEqualByComparingTo("10.00");
        assertThat(t.discount()).isEqualByComparingTo("10.00");
        assertThat(t.vat()).isEqualByComparingTo("13.50");
        assertThat(t.total()).isEqualByComparingTo("103.50");
    }

    @Test void mixedRatesKeepEachLinesOwnVat() {
        var t = PosPricingRules.totals(List.of(line("1", "100.00", "15", "0"), line("1", "50.00", "0", "0")), null);
        assertThat(t.vat()).isEqualByComparingTo("15.00");
        assertThat(t.total()).isEqualByComparingTo("165.00");
    }

    @Test void theVatLabelNamesTheRateOnlyWhenEveryLineHasTheSame() {
        assertThat(PosPricingRules.vatLabel(List.of(d("15.00"), d("15")))).isEqualTo("VAT (15%)");
        assertThat(PosPricingRules.vatLabel(List.of(d("0.00")))).isEqualTo("VAT (0%)");
        assertThat(PosPricingRules.vatLabel(List.of(d("15"), d("0")))).isEqualTo("VAT");
        assertThat(PosPricingRules.vatLabel(List.of())).isEqualTo("VAT");
    }

    @Test void badLinesAreNamedInPlainWords() {
        assertThat(PosPricingRules.lineProblem(d("0"), d("1"), null)).contains("Quantity");
        assertThat(PosPricingRules.lineProblem(d("1"), d("-1"), null)).contains("Price");
        assertThat(PosPricingRules.lineProblem(d("1"), d("1"), d("101"))).contains("Discount");
        assertThat(PosPricingRules.lineProblem(d("1"), d("0"), d("100"))).isNull();
    }

    private static PosTransactionItem inclusive(String qty, String shelf, String rate, String discPct) {
        var l = PosInclusiveRules.line(d(shelf), d(qty), d(discPct), d(rate));
        return PosTransactionItem.createInclusive(null, java.util.UUID.randomUUID(), null, "x", null, d(qty), d(shelf), d(rate), d(discPct),
                l.discountAmount(), l.vat(), l.gross());
    }

    @Test void anInclusiveLineChargesTheShelfPriceAndCarriesTheTaxInsideIt() {
        var t = PosPricingRules.totals(List.of(inclusive("1", "115.00", "15", "0")), null);
        assertThat(t.total()).isEqualByComparingTo("115.00");
        assertThat(t.vat()).isEqualByComparingTo("15.00");
        assertThat(t.subtotal()).isEqualByComparingTo("100.00");   // subtotal - discount + VAT = total still reads true
    }

    @Test void theReceiptIdentityHoldsForInclusiveCartsWithAndWithoutADiscount() {
        for (String pct : new String[]{null, "10", "7.5"}) {
            var t = PosPricingRules.totals(List.of(inclusive("2", "49.99", "15", "5"), inclusive("1", "10.00", "15", "0")), pct == null ? null : d(pct));
            assertThat(t.subtotal().subtract(t.discount()).add(t.vat())).isEqualByComparingTo(t.total());
        }
    }

    @Test void aSaleDiscountOnInclusiveLinesTakesTheTaxPartOfWhatIsLeft() {
        var t = PosPricingRules.totals(List.of(inclusive("1", "115.00", "15", "0")), d("10"));
        assertThat(t.saleDiscount()).isEqualByComparingTo("11.50");
        assertThat(t.total()).isEqualByComparingTo("103.50");
        assertThat(t.vat()).isEqualByComparingTo("13.50");
    }

    @Test void inclusiveAndExclusiveLinesInOneCartEachKeepTheirOwnMethod() {
        var t = PosPricingRules.totals(List.of(inclusive("1", "115.00", "15", "0"), line("1", "100.00", "15", "0")), d("10"));
        assertThat(t.total()).isEqualByComparingTo("207.00");   // (115 + 100) less 21.50 share, the exclusive one then taxed on top
    }
}
