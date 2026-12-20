package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScPaymentHoldRulesTest {
    @Test void pendingChangeHolds() { assertThat(ScPaymentHoldRules.problem(true, "123", "123")).contains("waiting to be verified"); }
    @Test void differentAccountHolds() { assertThat(ScPaymentHoldRules.problem(false, "62 123 456", "99887766")).contains("not the verified account"); }
    @Test void sameAccountWithDifferentSpacingPays() { assertThat(ScPaymentHoldRules.problem(false, "62-123 456", "62123456")).isNull(); }
    @Test void nothingToCompareMeansPay() {
        assertThat(ScPaymentHoldRules.problem(false, null, "123")).isNull();
        assertThat(ScPaymentHoldRules.problem(false, "123", "")).isNull();
    }
}
