package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosCashMovementRules.Type;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosCashMovementRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void kindsParseAndOthersAreRefused() {
        assertThat(Type.parse(" drop ")).isEqualTo(Type.DROP);
        assertThat(Type.parse("paid_out")).isEqualTo(Type.PAID_OUT);
        assertThat(Type.parse("PAID_IN")).isEqualTo(Type.PAID_IN);
        assertThatThrownBy(() -> Type.parse(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Type.parse("LOSS")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void aPaidOutNeedsAReasonOtherKindsDoNot() {
        assertThatThrownBy(() -> PosCashMovementRules.checkedReason(Type.PAID_OUT, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosCashMovementRules.checkedReason(Type.PAID_OUT, "   ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(PosCashMovementRules.checkedReason(Type.DROP, "  ")).isNull();
        assertThat(PosCashMovementRules.checkedReason(Type.PAID_OUT, " cleaner ")).isEqualTo("cleaner");
        assertThat(PosCashMovementRules.checkedReason(Type.DROP, "x".repeat(200))).hasSize(200);
        assertThatThrownBy(() -> PosCashMovementRules.checkedReason(Type.DROP, "x".repeat(201))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void theAmountMustBePositiveWithAtMostTwoDecimals() {
        assertThatThrownBy(() -> PosCashMovementRules.checkedAmount(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosCashMovementRules.checkedAmount(d("0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosCashMovementRules.checkedAmount(d("-1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosCashMovementRules.checkedAmount(d("1.005"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(PosCashMovementRules.checkedAmount(d("2")).toPlainString()).isEqualTo("2.00");
        assertThat(PosCashMovementRules.checkedAmount(d("1.500")).toPlainString()).isEqualTo("1.50");
    }

    @Test void outflowsTakeAwayAndPaidInsAdd() {
        assertThat(PosCashMovementRules.signed(Type.DROP, d("10"))).isEqualByComparingTo("-10");
        assertThat(PosCashMovementRules.signed(Type.PAID_OUT, d("10"))).isEqualByComparingTo("-10");
        assertThat(PosCashMovementRules.signed(Type.PAID_IN, d("10"))).isEqualByComparingTo("10");
    }

    @Test void aDrawerCannotGoBelowZero() {
        assertThat(PosCashMovementRules.drawerWouldGoNegative(d("200"), d("-150"))).isFalse();
        assertThat(PosCashMovementRules.drawerWouldGoNegative(d("200"), d("-200"))).isFalse();
        assertThat(PosCashMovementRules.drawerWouldGoNegative(d("200"), d("-250"))).isTrue();
        assertThat(PosCashMovementRules.drawerWouldGoNegative(null, null)).isFalse();
    }
}
