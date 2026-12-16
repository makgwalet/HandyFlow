package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosPaymentRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test void aSingleMethodSaleIsOneLegForTheWholeTotal() {
        var legs = PosPaymentRules.legs("CASH", d("115.00"), d("200"), null, null);
        assertThat(legs).hasSize(1);
        assertThat(legs.get(0).amount()).isEqualByComparingTo("115.00");
        assertThat(legs.get(0).tendered()).isEqualByComparingTo("200.00");
        assertThat(PosPaymentRules.change(legs.get(0))).isEqualByComparingTo("85.00");
    }

    @Test void cashWithNoTenderedAmountIsTakenAsExactlyPaid() {
        var leg = PosPaymentRules.legs("CASH", d("50"), null, null, null).get(0);
        assertThat(leg.tendered()).isEqualByComparingTo("50.00");
        assertThat(PosPaymentRules.change(leg)).isEqualByComparingTo("0");
    }

    @Test void aCardLegNeverHasATenderedAmountAndKeepsATrimmedReference() {
        var leg = PosPaymentRules.legs("CARD", d("80"), d("999"), "  AUTH-1 ", null).get(0);
        assertThat(leg.tendered()).isNull();
        assertThat(leg.ref()).isEqualTo("AUTH-1");
        assertThat(PosPaymentRules.legs("CARD", d("80"), null, "   ", null).get(0).ref()).isNull();
    }

    @Test void aSplitSaleHasOneLegPerLineAndTheLegsMatchTheTotalInCents() {
        var split = List.of(
                new SplitPaymentLine("CASH", d("200.00"), d("250"), null),
                new SplitPaymentLine("CARD", d("150.00"), null, "AUTH-9"));
        var legs = PosPaymentRules.legs("SPLIT", d("350.00"), null, null, split);
        assertThat(legs).extracting(PosPaymentRules.Leg::method).containsExactly("CASH", "CARD");
        assertThat(PosPaymentRules.legsMatchTotal(legs, d("350.0"))).isTrue();
        assertThat(PosPaymentRules.legsMatchTotal(legs, d("350.02"))).isFalse();
        assertThat(PosPaymentRules.change(legs.get(0))).isEqualByComparingTo("50.00");
    }

    @Test void subCentLegsAreRoundedPerLegSoTheMismatchIsDetectedNotHidden() {
        var split = List.of(
                new SplitPaymentLine("CASH", d("200.005"), null, null),
                new SplitPaymentLine("CARD", d("149.995"), null, "X"));
        var legs = PosPaymentRules.legs("SPLIT", d("350.00"), null, null, split);
        assertThat(PosPaymentRules.legsMatchTotal(legs, d("350.00"))).isFalse();
    }

    @Test void aSplitMethodWithNoLinesFallsBackToOneLeg() {
        assertThat(PosPaymentRules.legs("SPLIT", d("10"), null, null, List.of())).hasSize(1);
        assertThat(PosPaymentRules.legs(null, d("10"), null, null, null).get(0).method()).isEqualTo("CASH");
    }

    @Test void shortTenderGivesNoNegativeChange() {
        var leg = new PosPaymentRules.Leg("CASH", d("100"), d("90"), null);
        assertThat(PosPaymentRules.change(leg)).isEqualByComparingTo("0");
    }

    @Test void refundableNeverGoesBelowZero() {
        assertThat(PosPaymentRules.refundable(d("100"), d("30"))).isEqualByComparingTo("70.00");
        assertThat(PosPaymentRules.refundable(d("100"), d("100"))).isEqualByComparingTo("0");
        assertThat(PosPaymentRules.refundable(d("100"), d("120"))).isEqualByComparingTo("0");
    }

    @Test void aRefundGoesBackByTheOriginalMethodUnlessAManagerChoosesAnother() {
        assertThat(PosPaymentRules.refundMethodAllowed("CARD", null, false)).isTrue();
        assertThat(PosPaymentRules.refundMethodAllowed("CARD", "CARD", false)).isTrue();
        assertThat(PosPaymentRules.refundMethodAllowed("CARD", "CASH", false)).isFalse();
        assertThat(PosPaymentRules.refundMethodAllowed("CARD", "CASH", true)).isTrue();
    }

    @Test void onlyAFilledReferenceThatWasSeenBeforeIsFlagged() {
        assertThat(PosPaymentRules.looksLikeReuse("A1", true)).isTrue();
        assertThat(PosPaymentRules.looksLikeReuse("A1", false)).isFalse();
        assertThat(PosPaymentRules.looksLikeReuse(" ", true)).isFalse();
        assertThat(PosPaymentRules.looksLikeReuse(null, true)).isFalse();
    }
}
