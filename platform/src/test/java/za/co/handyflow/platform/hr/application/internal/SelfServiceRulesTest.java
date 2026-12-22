package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SelfServiceRulesTest {

    @Test
    @DisplayName("Active and suspended employees use self-service; a leaver does not")
    void whoMayUse() {
        assertThat(SelfServiceRules.mayUse("ACTIVE")).isTrue();
        assertThat(SelfServiceRules.mayUse("SUSPENDED")).isTrue();
        assertThat(SelfServiceRules.mayUse("TERMINATED")).isFalse();
        assertThat(SelfServiceRules.mayUse(null)).isFalse();
    }

    @Test
    @DisplayName("A payslip is read only by its owner and only once its run is issued")
    void payslips() {
        assertThat(SelfServiceRules.mayReadOwnPayslip(true, true)).isTrue();
        assertThat(SelfServiceRules.mayReadOwnPayslip(true, false)).isFalse();
        assertThat(SelfServiceRules.mayReadOwnPayslip(false, true)).isFalse();
        assertThat(SelfServiceRules.mayReadOwnPayslip(false, false)).isFalse();
    }

    @Test
    @DisplayName("An employee cancels only their own request, and only while it is waiting")
    void cancelling() {
        assertThat(SelfServiceRules.cancelProblem(true, "PENDING") == null).isTrue();
        assertThat(SelfServiceRules.cancelProblem(true, "APPROVED") != null).isTrue();
        assertThat(SelfServiceRules.cancelProblem(true, "REJECTED") != null).isTrue();
        assertThat(SelfServiceRules.cancelProblem(true, "CANCELLED") != null).isTrue();
        assertThat(SelfServiceRules.cancelProblem(false, "PENDING") != null).isTrue();
    }

    @Test
    @DisplayName("The list of requests is limited to the one employee")
    void ownOnly() {
        UUID id = UUID.randomUUID();
        assertThat(SelfServiceRules.ownOnly(id).size()).isEqualTo(1);
        assertThat(SelfServiceRules.ownOnly(id).contains(id)).isTrue();
    }
}
