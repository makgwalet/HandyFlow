package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosExchangeRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test void equalAmountsAreEven() {
        var s = PosExchangeRules.settle(d("115.00"), d("115"));
        assertThat(s.kind()).isEqualTo(PosExchangeRules.Kind.EVEN);
        assertThat(s.difference()).isEqualByComparingTo("0");
    }

    @Test void aDearerExchangeHasTheCustomerPayTheDifference() {
        var s = PosExchangeRules.settle(d("115.00"), d("230.00"));
        assertThat(s.kind()).isEqualTo(PosExchangeRules.Kind.CUSTOMER_PAYS);
        assertThat(s.difference()).isEqualByComparingTo("115.00");
    }

    @Test void aCheaperExchangeIsRefusedWithAClearMessage() {
        var s = PosExchangeRules.settle(d("230.00"), d("115.00"));
        assertThat(s.kind()).isEqualTo(PosExchangeRules.Kind.NEW_IS_LOWER);
        assertThat(PosExchangeRules.lowerProblem(s)).contains("R115.00").contains("not built yet");
        assertThat(PosExchangeRules.lowerProblem(PosExchangeRules.settle(d("1"), d("1")))).isNull();
    }

    @Test void halfCentsRoundTheSameWayOnBothSides() {
        assertThat(PosExchangeRules.settle(d("10.004"), d("10.00")).kind()).isEqualTo(PosExchangeRules.Kind.EVEN);
    }

    @Test void theDifferenceMustBePaidByCashCardOrEftAndOnlyWhenThereIsOne() {
        var pays = PosExchangeRules.settle(d("100"), d("150"));
        assertThat(PosExchangeRules.differenceMethodProblem(pays, null)).contains("R50.00");
        assertThat(PosExchangeRules.differenceMethodProblem(pays, "VOUCHER")).isNotNull();
        assertThat(PosExchangeRules.differenceMethodProblem(pays, "ACCOUNT")).isNotNull();
        assertThat(PosExchangeRules.differenceMethodProblem(pays, "CARD")).isNull();
        var even = PosExchangeRules.settle(d("100"), d("100"));
        assertThat(PosExchangeRules.differenceMethodProblem(even, null)).isNull();
        assertThat(PosExchangeRules.differenceMethodProblem(even, "CASH")).contains("even");
    }

    @Test void theSaleIsPaidByTheReturnedAmountAsAVoucherLegThenTheDifference() {
        var pays = PosExchangeRules.settle(d("115"), d("230"));
        List<SplitPaymentLine> cash = PosExchangeRules.saleLegs(d("115"), pays, "CASH", d("200"), "ignored");
        assertThat(cash).extracting(SplitPaymentLine::paymentMethod).containsExactly("VOUCHER", "CASH");
        assertThat(cash.get(0).amount()).isEqualByComparingTo("115.00");
        assertThat(cash.get(1).amount()).isEqualByComparingTo("115.00");
        assertThat(cash.get(1).amountTendered()).isEqualByComparingTo("200");
        assertThat(cash.get(1).paymentRef()).isNull();
        List<SplitPaymentLine> card = PosExchangeRules.saleLegs(d("115"), pays, "CARD", d("200"), "AUTH-9");
        assertThat(card.get(1).amountTendered()).isNull();
        assertThat(card.get(1).paymentRef()).isEqualTo("AUTH-9");
    }

    @Test void anEvenExchangeIsOneVoucherLegAndNoCash() {
        var even = PosExchangeRules.settle(d("115"), d("115"));
        assertThat(PosExchangeRules.saleLegs(d("115"), even, null, null, null))
                .singleElement().satisfies(l -> assertThat(l.paymentMethod()).isEqualTo("VOUCHER"));
    }
}
