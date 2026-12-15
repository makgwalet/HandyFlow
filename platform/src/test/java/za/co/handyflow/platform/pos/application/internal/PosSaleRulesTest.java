package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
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
        for (String m : List.of("CASH", "CARD", "EFT", "ACCOUNT", "SPLIT", "VOUCHER")) {
            assertThatCode(() -> PosSaleRules.validate(req(m, ONE, TEN, null, null))).doesNotThrowAnyException();
        }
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
}
