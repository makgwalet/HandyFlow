package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PayRunBatchRulesTest {
    @Test
    void offUnlessAWholeSizeOfTwoOrMoreIsGiven() {
        assertThat(PayRunBatchRules.effective(null) == 0).isTrue();
        assertThat(PayRunBatchRules.effective(0) == 0).isTrue();
        assertThat(PayRunBatchRules.effective(1) == 0).isTrue();
        assertThat(PayRunBatchRules.effective(-50) == 0).isTrue();
        assertThat(PayRunBatchRules.effective(2) == 2).isTrue();
        assertThat(PayRunBatchRules.effective(50) == 50).isTrue();
    }

    @Test
    void aHugeSizeIsHeldAtTheMaximum() {
        assertThat(PayRunBatchRules.MAX == 200).isTrue();
        assertThat(PayRunBatchRules.effective(200) == 200).isTrue();
        assertThat(PayRunBatchRules.effective(201) == 200).isTrue();
        assertThat(PayRunBatchRules.effective(Integer.MAX_VALUE) == 200).isTrue();
    }
}
