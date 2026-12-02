package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyRefundRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private static final BigDecimal DUE = new BigDecimal("575.00");

    private static RecAgencyInvoice paidInvoice() {
        RecAgencyInvoice inv = RecAgencyInvoice.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "RAI00001", "Placement fee",
                TODAY, TODAY.plusDays(30), new BigDecimal("1000.00"), new BigDecimal("150.00"));
        inv.markSent();
        inv.recordPayment(new BigDecimal("1150.00"));
        return inv;
    }

    @Test
    void aPaidInvoiceThatIsCreditedLeavesARefundDueThatRefundsReduce() {
        RecAgencyInvoice inv = paidInvoice();
        assertThat(inv.refundDue()).isEqualByComparingTo("0");
        inv.applyCredit(new BigDecimal("575.00"));
        assertThat(inv.refundDue()).isEqualByComparingTo("575.00");
        inv.applyRefund(new BigDecimal("200.00"));
        assertThat(inv.refundDue()).isEqualByComparingTo("375.00");
        inv.applyRefund(new BigDecimal("375.00"));
        assertThat(inv.refundDue()).isEqualByComparingTo("0");
    }

    @Test
    void aValidRefundPasses() {
        RecAgencyRefundRules.check(DUE, new BigDecimal("575.00"), "EFT", TODAY, TODAY);
        RecAgencyRefundRules.check(DUE, new BigDecimal("0.01"), "CASH", TODAY.minusDays(3), TODAY);
    }

    @Test
    void refundsAboveWhatIsOwedAreRefused() {
        assertThatThrownBy(() -> RecAgencyRefundRules.check(DUE, new BigDecimal("575.01"), "EFT", TODAY, TODAY))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("575.00");
    }

    @Test
    void nothingDueMeansNoRefund() {
        assertThatThrownBy(() -> RecAgencyRefundRules.check(BigDecimal.ZERO, new BigDecimal("1.00"), "EFT", TODAY, TODAY))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("Nothing is owed back");
    }

    @Test
    void badAmountMethodOrDateIsRefused() {
        assertThatThrownBy(() -> RecAgencyRefundRules.check(DUE, BigDecimal.ZERO, "EFT", TODAY, TODAY)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> RecAgencyRefundRules.check(DUE, new BigDecimal("1"), "BITCOIN", TODAY, TODAY)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> RecAgencyRefundRules.check(DUE, new BigDecimal("1"), "EFT", TODAY.plusDays(1), TODAY))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("future");
    }
}
