package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScSupplierPrivacyRulesTest {
    @Test void retentionYears() {
        assertThat(ScSupplierPrivacyRules.yearsProblem(5)).isNull();
        assertThat(ScSupplierPrivacyRules.yearsProblem(1)).contains("at least 2");
        assertThat(ScSupplierPrivacyRules.yearsProblem(60)).contains("too long");
    }
    @Test void onlyIdleInactiveSuppliersCanBeAnonymised() {
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("INACTIVE", 0, 0, false)).isNull();
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("BLACKLISTED", 0, 0, false)).isNull();
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("ACTIVE", 0, 0, false)).contains("inactive");
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("INACTIVE", 2, 0, false)).contains("2 open purchase orders");
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("INACTIVE", 0, 1, false)).contains("1 unpaid invoice");
        assertThat(ScSupplierPrivacyRules.anonymiseProblem("INACTIVE", 0, 0, true)).contains("already been removed");
    }
}
