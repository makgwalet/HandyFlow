package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosCashUpRulesTest {

    private static SplitPaymentLine leg(String m, String amt) {
        return new SplitPaymentLine(m, new BigDecimal(amt), null, null);
    }

    @Test void cardEftAndSplitJoinASession_accountAndVoucherNever() {
        assertThat(PosCashUpRules.joinsSession("CARD")).isTrue();
        assertThat(PosCashUpRules.joinsSession("EFT")).isTrue();
        assertThat(PosCashUpRules.joinsSession("SPLIT")).isTrue();
        assertThat(PosCashUpRules.joinsSession("ACCOUNT")).isFalse();
        assertThat(PosCashUpRules.joinsSession("VOUCHER")).isFalse();
        assertThat(PosCashUpRules.joinsSession("CASH")).isFalse(); // cash is handled by the required-session rule
        assertThat(PosCashUpRules.joinsSession(null)).isFalse();
    }

    @Test void cashPortionIsTheSumOfCashLegs() {
        assertThat(PosCashUpRules.cashPortion(List.of(leg("CASH", "40.00"), leg("CARD", "60.00"), leg("CASH", "10.50"))))
                .isEqualByComparingTo("50.50");
        assertThat(PosCashUpRules.cashPortion(List.of(leg("CARD", "60.00")))).isEqualByComparingTo("0");
        assertThat(PosCashUpRules.cashPortion(null)).isEqualByComparingTo("0");
        assertThat(PosCashUpRules.cashPortion(List.of())).isEqualByComparingTo("0");
    }

    @Test void expectedCashIsCashSalesPlusSplitCashMinusCashRefunds() {
        assertThat(PosCashUpRules.expectedCash(new BigDecimal("1000"), new BigDecimal("50.50"), new BigDecimal("115")))
                .isEqualByComparingTo("935.50");
        assertThat(PosCashUpRules.expectedCash(null, null, null)).isEqualByComparingTo("0");
    }
}
