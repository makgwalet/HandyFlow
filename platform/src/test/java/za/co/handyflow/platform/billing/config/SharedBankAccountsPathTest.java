package za.co.handyflow.platform.billing.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Module seam step 3 (audit F8): the shared bank-account list must never be refused for a missing module. */
class SharedBankAccountsPathTest {

    @Test
    void sharedBankAccountsAreNotMappedToAnyModule() {
        assertThat(ModuleEntitlementPaths.moduleFor("/api/v1/bank-accounts")).isEmpty();
        assertThat(ModuleEntitlementPaths.moduleFor("/api/v1/bank-accounts/")).isEmpty();
    }

    @Test
    void accountingsOwnBankScreensStayInAccounting() {
        assertThat(ModuleEntitlementPaths.moduleFor("/api/v1/accounting/bank-accounts")).contains("accounting");
    }
}
