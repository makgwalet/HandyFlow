package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;
import za.co.handyflow.platform.shared.BusinessException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosSaleRulesTest {

    private static ProcessSaleRequest req(String method, BigDecimal qty, BigDecimal price, BigDecimal lineDisc, BigDecimal txnDisc) {
        return new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Mug", qty, price, lineDisc)),
                method, null, null, null, txnDisc, null, null);
    }

    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal TEN = BigDecimal.TEN;

    @Test void aNormalSaleIsAccepted() {
        assertThatCode(() -> PosSaleRules.validate(req("CARD", ONE, TEN, null, null))).doesNotThrowAnyException();
        assertThatCode(() -> PosSaleRules.validate(req("CASH", new BigDecimal("0.250"), BigDecimal.ZERO, new BigDecimal("100"), new BigDecimal("0")))).doesNotThrowAnyException();
    }

    @Test void everyKnownPaymentMethodIsAccepted() {
        for (String m : List.of("CASH", "CARD", "EFT", "ACCOUNT", "VOUCHER")) {
            assertThatCode(() -> PosSaleRules.validate(req(m, ONE, TEN, null, null))).doesNotThrowAnyException();
        }
        assertThatCode(() -> PosSaleRules.validate(split(leg("CASH", "6"), leg("CARD", "4")))).doesNotThrowAnyException();
    }

    private static SplitPaymentLine leg(String method, String amount) { return new SplitPaymentLine(method, amount == null ? null : new BigDecimal(amount), null, null); }

    private static ProcessSaleRequest split(SplitPaymentLine... legs) {
        return new ProcessSaleRequest(null, null, List.of(new ProcessSaleRequest.SaleLineItem(null, "Mug", ONE, TEN, null)),
                "SPLIT", null, null, List.of(legs), null, null, null);
    }

    /** POS-1 (B3): a negative leg lowered expected cash and let a cashier take the difference from the drawer. */
    @Test void splitLegsMustBeMoneyIn() {
        assertThatThrownBy(() -> PosSaleRules.validate(split(leg("CASH", "-900"), leg("CARD", "1000")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PosSaleRules.validate(split(leg("CASH", "0"), leg("CARD", "10")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PosSaleRules.validate(split(leg("CASH", null), leg("CARD", "10")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PosSaleRules.validate(split(leg("BANANA", "5"), leg("CARD", "5")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PosSaleRules.validate(split(leg("SPLIT", "5"), leg("CARD", "5")))).isInstanceOf(BusinessException.class);
    }

    @Test void aSplitSaleNeedsLegsAndOtherSalesTakeNone() {
        assertThat(PosSaleRules.splitProblem("SPLIT", null)).isNotNull();
        assertThat(PosSaleRules.splitProblem("SPLIT", List.of())).isNotNull();
        assertThat(PosSaleRules.splitProblem("CASH", List.of(leg("CASH", "5")))).isNotNull();
        assertThat(PosSaleRules.splitProblem("CASH", null)).isNull();
        assertThat(PosSaleRules.splitProblem("CASH", List.of())).isNull();
        assertThat(PosSaleRules.splitProblem("SPLIT", List.of(leg("VOUCHER", "10")))).isNull();
    }

    @Test void unknownOrMissingPaymentMethodIsRejected() {
        assertThatThrownBy(() -> PosSaleRules.validate(req("BITCOIN", ONE, TEN, null, null))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PosSaleRules.validate(req(null, ONE, TEN, null, null))).isInstanceOf(BusinessException.class);
    }

    @Test void zeroNegativeOrMissingQuantityIsRejected() {
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", BigDecimal.ZERO, TEN, null, null))).hasMessageContaining("Quantity");
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", new BigDecimal("-1"), TEN, null, null))).hasMessageContaining("Quantity");
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", null, TEN, null, null))).hasMessageContaining("Quantity");
    }

    @Test void negativeOrMissingPriceIsRejected() {
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", ONE, new BigDecimal("-0.01"), null, null))).hasMessageContaining("Price");
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", ONE, null, null, null))).hasMessageContaining("Price");
    }

    @Test void discountsOutsideZeroToHundredAreRejected() {
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", ONE, TEN, new BigDecimal("100.01"), null))).hasMessageContaining("Discount");
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", ONE, TEN, new BigDecimal("-1"), null))).hasMessageContaining("Discount");
        assertThatThrownBy(() -> PosSaleRules.validate(req("CARD", ONE, TEN, null, new BigDecimal("150")))).hasMessageContaining("Transaction discount");
    }

    @Test void priceControl_customItemNeedsASupervisor() {
        assertThat(PosSaleRules.priceControlViolation("Mug", false, null, TEN, null, BigDecimal.ZERO)).isPresent();
    }

    @Test void priceControl_samePriceNoDiscountIsFine_evenWithDifferentScale() {
        assertThat(PosSaleRules.priceControlViolation("Mug", true, new BigDecimal("100.00"), new BigDecimal("100"), null, BigDecimal.ZERO)).isEmpty();
    }

    @Test void priceControl_anyOtherPriceNeedsASupervisor() {
        assertThat(PosSaleRules.priceControlViolation("Mug", true, new BigDecimal("100.00"), new BigDecimal("99.99"), null, BigDecimal.ZERO))
                .hasValueSatisfying(m -> assertThat(m).contains("100.00"));
    }

    @Test void priceControl_noKnownCataloguePriceMeansNoPriceCheck() {
        assertThat(PosSaleRules.priceControlViolation("Mug", true, null, new BigDecimal("5"), null, BigDecimal.ZERO)).isEmpty();
    }

    @Test void priceControl_discountLimitIsInclusive() {
        BigDecimal limit = new BigDecimal("5.00");
        assertThat(PosSaleRules.priceControlViolation("Mug", true, TEN, TEN, new BigDecimal("5.00"), limit)).isEmpty();
        assertThat(PosSaleRules.priceControlViolation("Mug", true, TEN, TEN, new BigDecimal("5.01"), limit)).isPresent();
        assertThat(PosSaleRules.transactionDiscountViolation(new BigDecimal("5"), limit)).isEmpty();
        assertThat(PosSaleRules.transactionDiscountViolation(new BigDecimal("6"), limit)).isPresent();
        assertThat(PosSaleRules.transactionDiscountViolation(null, BigDecimal.ZERO)).isEmpty();
    }

    // ── Card numbers are never captured (OD-06/14) ─────────────────────────────

    private static ProcessSaleRequest withRef(String method, String ref, List<za.co.handyflow.platform.pos.dto.SplitPaymentLine> split) {
        return new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Mug", ONE, TEN, null)),
                method, null, ref, split, null, null, null);
    }

    @Test void aCardNumberIsRefusedInAnyCommonShape() {
        for (String ref : List.of("4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111", "378282246310005",
                "auth 4111 1111 1111 1111 ok", "4111111111111", "4111111111111111111")) {
            assertThatThrownBy(() -> PosSaleRules.validate(withRef("CARD", ref, null)))
                    .as(ref).isInstanceOf(BusinessException.class).hasMessageContaining("card number");
        }
    }

    @Test void theMessageNeverRepeatsTheNumber() {
        assertThatThrownBy(() -> PosSaleRules.validate(withRef("CARD", "4111 1111 1111 1111", null)))
                .hasMessageNotContaining("4111");
    }

    @Test void normalReferencesAreAccepted() {
        for (String ref : List.of(null, "", "A1B2C3", "123456", "AUTH 884213", "EFT-20261217-001", "4111 1111 1111",
                "12345678901234567890", "FNB 2026 12 17 0099")) {
            assertThatCode(() -> PosSaleRules.validate(withRef("EFT", ref, null))).as(String.valueOf(ref)).doesNotThrowAnyException();
        }
    }

    @Test void aSplitLegIsCheckedToo() {
        var legs = List.of(new za.co.handyflow.platform.pos.dto.SplitPaymentLine("CASH", TEN, TEN, null),
                new za.co.handyflow.platform.pos.dto.SplitPaymentLine("CARD", TEN, null, "4111111111111111"));
        assertThatThrownBy(() -> PosSaleRules.validate(withRef("SPLIT", null, legs))).isInstanceOf(BusinessException.class);
        var ok = List.of(new za.co.handyflow.platform.pos.dto.SplitPaymentLine("CARD", TEN, null, "AUTH 884213"));
        assertThatCode(() -> PosSaleRules.validate(withRef("SPLIT", null, ok))).doesNotThrowAnyException();
    }

    // ── Voucher tender (G0) ────────────────────────────────────────────────────

    @Test void voucherIsAllowedWhileTheSettingIsOff() {
        assertThat(PosSaleRules.voucherProblem(req("VOUCHER", ONE, TEN, null, null), false, false)).isNull();
    }

    @Test void voucherIsRefusedOnItsOwnOrAsASplitLegWhenOn() {
        assertThat(PosSaleRules.voucherProblem(req("VOUCHER", ONE, TEN, null, null), true, false)).isEqualTo(PosSaleRules.VOUCHER_MESSAGE);
        var legs = List.of(new za.co.handyflow.platform.pos.dto.SplitPaymentLine("CASH", TEN, TEN, null),
                new za.co.handyflow.platform.pos.dto.SplitPaymentLine("VOUCHER", TEN, null, null));
        assertThat(PosSaleRules.voucherProblem(withRef("SPLIT", null, legs), true, false)).isNotNull();
    }

    @Test void otherTendersAndExchangesAreNeverRefused() {
        for (String m : List.of("CASH", "CARD", "EFT", "ACCOUNT")) assertThat(PosSaleRules.voucherProblem(req(m, ONE, TEN, null, null), true, false)).isNull();
        var legs = List.of(new za.co.handyflow.platform.pos.dto.SplitPaymentLine("VOUCHER", TEN, null, null));
        assertThat(PosSaleRules.voucherProblem(withRef("SPLIT", null, legs), true, true)).isNull();
    }

    private static ProcessSaleRequest forCustomer(String method, java.util.UUID customer, List<za.co.handyflow.platform.pos.dto.SplitPaymentLine> split) {
        return new ProcessSaleRequest(customer, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Mug", ONE, TEN, null)), method, null, null, split, null, null, null);
    }

    @Test void anAccountSaleNeedsAChosenCustomerWhenTheSettingIsOn() {
        assertThat(PosSaleRules.accountProblem(forCustomer("ACCOUNT", null, null), true, false, false)).isEqualTo(PosSaleRules.ACCOUNT_NEEDS_CUSTOMER);
        assertThat(PosSaleRules.accountProblem(forCustomer("ACCOUNT", java.util.UUID.randomUUID(), null), true, false, false)).isNull();
    }

    @Test void aBlockedCustomerCannotBuyOnAccountWhenTheSettingIsOn() {
        assertThat(PosSaleRules.accountProblem(forCustomer("ACCOUNT", java.util.UUID.randomUUID(), null), true, false, true)).isEqualTo(PosSaleRules.ACCOUNT_CUSTOMER_BLOCKED);
    }

    @Test void anAccountLegOfASplitCountsAsAnAccountSale() {
        var legs = List.of(new za.co.handyflow.platform.pos.dto.SplitPaymentLine("ACCOUNT", TEN, null, null));
        assertThat(PosSaleRules.accountProblem(forCustomer("SPLIT", null, legs), true, false, false)).isEqualTo(PosSaleRules.ACCOUNT_NEEDS_CUSTOMER);
    }

    @Test void otherMethodsTheSettingOffAndExchangesAreNeverAffected() {
        assertThat(PosSaleRules.accountProblem(forCustomer("CASH", null, null), true, false, true)).isNull();
        assertThat(PosSaleRules.accountProblem(forCustomer("ACCOUNT", null, null), false, false, true)).isNull();
        assertThat(PosSaleRules.accountProblem(forCustomer("ACCOUNT", null, null), true, true, true)).isNull();
    }

    @Test void theTillsOwnSaleIdMustLookLikeAnIdOrBeAbsent() {
        assertThat(PosSaleRules.clientTransactionIdProblem(null)).isNull();
        assertThat(PosSaleRules.clientTransactionIdProblem("  ")).isNull();
        assertThat(PosSaleRules.clientTransactionIdProblem("3f2b8c1e-5d44-4a7e-9a10-0c1d2e3f4a5b")).isNull();
        assertThat(PosSaleRules.clientTransactionIdProblem("k-lq3x9-ab12cd34")).isNull();
        assertThat(PosSaleRules.clientTransactionIdProblem("short")).contains("8 to 64");
        assertThat(PosSaleRules.clientTransactionIdProblem("x".repeat(65))).contains("8 to 64");
        assertThat(PosSaleRules.clientTransactionIdProblem("has a space in it")).contains("8 to 64");
        assertThat(PosSaleRules.clientTransactionId("  abc12345 ")).isEqualTo("abc12345");
        assertThat(PosSaleRules.clientTransactionId(" ")).isNull();
    }
}
