package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Reading a gift card tender out of a sale, and making sure the code goes no further than the first step. */
class PosCardTenderTest {

    private static final String CODE = "GC-7K2M-Q9XD-4T8B", CODE2 = "GC-AAAA-BBBB-CCCD", MASK = "GC-••••-••••-4T8B";
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final List<ProcessSaleRequest.SaleLineItem> ITEMS = List.of(new ProcessSaleRequest.SaleLineItem(UUID.randomUUID(), "Tap", d("1"), d("100"), null));

    private ProcessSaleRequest single(String method, String ref, BigDecimal tendered) {
        return new ProcessSaleRequest(null, null, ITEMS, method, tendered, ref, null, null, null, "note");
    }
    private ProcessSaleRequest split(SplitPaymentLine... legs) {
        return new ProcessSaleRequest(null, null, ITEMS, "SPLIT", null, null, List.of(legs), null, null, null);
    }

    @Test void aSaleWithNoCardIsLeftExactlyAsItWas() {
        var r = single("CASH", null, d("100"));
        assertThat(PosCardTender.usesCard(r)).isFalse();
        assertThat(PosCardTender.sanitise(r, c -> "X")).isSameAs(r);
        assertThat(PosCardTender.problem(r)).isNull();
        var s = split(new SplitPaymentLine("CASH", d("60"), d("60"), null), new SplitPaymentLine("VOUCHER", d("40"), null, "V1"));
        assertThat(PosCardTender.usesCard(s)).isFalse();                      // a plain VOUCHER leg is not a card
        assertThat(PosCardTender.sanitise(s, c -> "X")).isSameAs(s);
    }

    @Test void aSingleCardSaleBecomesAVoucherPaymentWithOnlyTheMask() {
        var out = PosCardTender.sanitise(single("GIFT_CARD", CODE, d("500")), c -> MASK);
        assertThat(out.paymentMethod()).isEqualTo("VOUCHER");
        assertThat(out.paymentRef()).isEqualTo(MASK).doesNotContain("7K2M");
        assertThat(out.amountTendered()).isNull();
        assertThat(out.notes()).isEqualTo("note");                            // nothing else changes
        assertThat(out.items()).isEqualTo(ITEMS);
        assertThat(PosCardTender.legs(single("GIFT_CARD", CODE, null))).containsExactly(new PosCardTender.Leg(CODE, null));
    }

    @Test void aSplitSaleKeepsItsOtherLegsAndMasksTheCardLeg() {
        var cash = new SplitPaymentLine("CASH", d("60"), d("100"), null);
        var out = PosCardTender.sanitise(split(cash, new SplitPaymentLine("GIFT_CARD", d("40"), null, CODE)), c -> MASK);
        assertThat(out.paymentMethod()).isEqualTo("SPLIT");
        assertThat(out.splitPayments().get(0)).isSameAs(cash);
        assertThat(out.splitPayments().get(1)).isEqualTo(new SplitPaymentLine("VOUCHER", d("40"), null, MASK));
        assertThat(out.toString()).doesNotContain("7K2M");
        assertThat(PosCardTender.legs(split(cash, new SplitPaymentLine("GIFT_CARD", d("40"), null, CODE), new SplitPaymentLine("GIFT_CARD", d("10"), null, CODE2))))
                .containsExactly(new PosCardTender.Leg(CODE, d("40")), new PosCardTender.Leg(CODE2, d("10")));
    }

    @Test void badCardTendersAreCaught() {
        assertThat(PosCardTender.problem(single("GIFT_CARD", " ", null))).contains("code");
        assertThat(PosCardTender.problem(single("GIFT_CARD", null, null))).contains("code");
        assertThat(PosCardTender.problem(split(new SplitPaymentLine("GIFT_CARD", d("0"), null, CODE)))).contains("more than zero");
        assertThat(PosCardTender.problem(split(new SplitPaymentLine("GIFT_CARD", d("-5"), null, CODE)))).contains("more than zero");
        assertThat(PosCardTender.problem(split(new SplitPaymentLine("GIFT_CARD", d("40"), null, null)))).contains("code");
        var cardLegOnCashSale = new ProcessSaleRequest(null, null, ITEMS, "CASH", d("100"), null, List.of(new SplitPaymentLine("GIFT_CARD", d("40"), null, CODE)), null, null, null);
        assertThat(PosCardTender.problem(cardLegOnCashSale)).contains("split payment or on its own");
        assertThat(PosCardTender.problem(split(new SplitPaymentLine("GIFT_CARD", d("40"), null, CODE)))).isNull();
    }
}
