package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosRefundRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void saleDiscountIsSharedByValue_andTheSharesAddUp() {
        assertThat(PosRefundRules.allocate(List.of(d("100"), d("200")), d("30")))
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class).containsExactly(d("10.00"), d("20.00"));
        List<BigDecimal> thirds = PosRefundRules.allocate(List.of(d("10"), d("10"), d("10")), d("10"));
        assertThat(thirds.stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("10");
    }

    @Test void vatIsTakenAfterTheSaleDiscount() {
        PosRefundRules.Priced p = PosRefundRules.priceWithSaleDiscount(List.of(d("100"), d("200")), List.of(d("15"), d("15")), d("30"));
        assertThat(p.vat()).isEqualByComparingTo("40.50");
        assertThat(p.total()).isEqualByComparingTo("310.50"); // the old way gave 315.00: VAT charged on the discount
    }

    @Test void mixedVatRatesAreRespected() {
        PosRefundRules.Priced p = PosRefundRules.priceWithSaleDiscount(List.of(d("100"), d("100")), List.of(d("15"), d("0")), d("20"));
        assertThat(p.vat()).isEqualByComparingTo("13.50");
        assertThat(p.total()).isEqualByComparingTo("193.50");
    }

    @Test void aRefundIsScaledToWhatWasPaid() {
        assertThat(PosRefundRules.scale(d("115"), d("310.50"), d("345"))).isEqualByComparingTo("103.50");
        assertThat(PosRefundRules.scale(d("115"), d("345"), d("345"))).isEqualByComparingTo("115.00");
    }

    @Test void aVoidRestoresOnlyWhatHasNotComeBack() {
        assertThat(PosRefundRules.qtyToRestore(d("5"), d("2"))).isEqualByComparingTo("3");
        assertThat(PosRefundRules.qtyToRestore(d("5"), d("5"))).isEqualByComparingTo("0");
        assertThat(PosRefundRules.qtyToRestore(d("5"), d("6"))).isEqualByComparingTo("0");
        assertThat(PosRefundRules.qtyToRestore(d("5"), BigDecimal.ZERO)).isEqualByComparingTo("5");
    }

    @Test void refundsAndFullyRefundedSalesCannotBeVoided() {
        assertThat(PosRefundRules.voidRefusal(true, false)).isPresent();
        assertThat(PosRefundRules.voidRefusal(false, true)).isPresent();
        assertThat(PosRefundRules.voidRefusal(false, false)).isEmpty();
    }

    @Test void refundLinesMatchTheirSaleLine() {
        UUID sale = UUID.randomUUID(), other = UUID.randomUUID(), cat = UUID.randomUUID();
        assertThat(PosRefundRules.refundLineMatches(sale, null, sale, null)).isTrue();   // linked, custom item
        assertThat(PosRefundRules.refundLineMatches(other, cat, sale, cat)).isFalse();   // linked to another line wins over catalogue match
        assertThat(PosRefundRules.refundLineMatches(null, cat, sale, cat)).isTrue();     // older line, same catalogue item
        assertThat(PosRefundRules.refundLineMatches(null, null, sale, null)).isFalse();  // older line, custom item: no way to tell
    }

    @Test void reasonCodeIsOptionalButMustBeKnownWhenGiven() {
        assertThat(PosRefundRules.reasonCodeProblem(null)).isEmpty();
        assertThat(PosRefundRules.reasonCodeProblem("FAULTY")).isEmpty();
        assertThat(PosRefundRules.reasonCodeProblem("CHANGED_MIND")).isEmpty();
        assertThat(PosRefundRules.reasonCodeProblem("because")).isPresent();
    }

    @Test void refundLimitIsInclusiveAndNullMeansNoLimit() {
        assertThat(PosRefundRules.refundLimitProblem(d("500.00"), null)).isEmpty();
        assertThat(PosRefundRules.refundLimitProblem(d("500.00"), d("500"))).isEmpty();
        assertThat(PosRefundRules.refundLimitProblem(d("500.01"), d("500"))).hasValueSatisfying(m -> assertThat(m).contains("500.00").contains("500.01"));
        assertThat(PosRefundRules.refundLimitProblem(d("0.01"), BigDecimal.ZERO)).isPresent();
    }

    // ── POS-1 ───────────────────────────────────────────────────────────────

    private static PosRefundRules.Line line(UUID id, String qty) { return new PosRefundRules.Line(id, qty == null ? null : new BigDecimal(qty)); }

    @Test void everyWayOfRefundingIsKnownAndStoreCreditIsOne() {
        assertThat(PosRefundRules.methodProblem(null)).isEmpty();
        for (String m : List.of("CASH", "CARD", "EFT", "ACCOUNT", "SPLIT", "VOUCHER", "STORE_CREDIT")) assertThat(PosRefundRules.methodProblem(m)).isEmpty();
        assertThat(PosRefundRules.methodProblem("BANANA")).isPresent();
        assertThat(PosRefundRules.methodProblem("EFT ")).isPresent();
    }

    /** B2: two lines for one item each passed a check against what was already saved, and the refund paid twice. */
    @Test void repeatedZeroAndNegativeLinesAreRefused() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(PosRefundRules.linesProblem(List.of(line(a, "1"), line(b, "2.5")))).isEmpty();
        assertThat(PosRefundRules.linesProblem(List.of(line(a, "1"), line(a, "1")))).isPresent();
        assertThat(PosRefundRules.linesProblem(List.of(line(a, "0")))).isPresent();
        assertThat(PosRefundRules.linesProblem(List.of(line(a, "-5")))).isPresent();
        assertThat(PosRefundRules.linesProblem(List.of(line(a, null)))).isPresent();
        assertThat(PosRefundRules.linesProblem(List.of(line(null, "1")))).isPresent();
        assertThat(PosRefundRules.linesProblem(List.of())).isPresent();
        assertThat(PosRefundRules.linesProblem(null)).isPresent();
    }
}
