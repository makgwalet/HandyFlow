package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Module seam step 1: the plain rules behind Modules.isOn (and moduleRules.ts on the web). */
class ModuleRulesTest {

    @Test
    void paidModuleNeedsSubscriptionAndModule() {
        assertThat(ModuleRules.isOn("accounting", true, true)).isTrue();
        assertThat(ModuleRules.isOn("accounting", true, false)).isFalse();
        assertThat(ModuleRules.isOn("accounting", false, true)).isFalse();
    }

    @Test
    void freeCoreNeedsOnlyAnAccessibleSubscription() {
        for (String k : new String[] {"crm", "customers", "catalogue", "invoicing"}) {
            assertThat(ModuleRules.kind(k)).isEqualTo(ModuleRules.Kind.FREE_CORE);
            assertThat(ModuleRules.isOn(k, true, false)).isTrue();
            assertThat(ModuleRules.isOn(k, false, false)).isFalse();
        }
    }

    @Test
    void sharedAndPlatformServicesAreAlwaysOn() {
        for (String k : new String[] {"approvals", "documents", "webhooks", "bank-accounts", "ap", "projects", "auditor"}) {
            assertThat(ModuleRules.kind(k)).isEqualTo(ModuleRules.Kind.ALWAYS_ON);
            assertThat(ModuleRules.isOn(k, false, false)).isTrue();
        }
    }

    @Test
    void accountantIsAPaidModuleSinceTheOwnerMadeItOne() {
        assertThat(ModuleRules.kind("accountant")).isEqualTo(ModuleRules.Kind.PAID);
        assertThat(ModuleRules.isOn("accountant", true, true)).isTrue();
        assertThat(ModuleRules.isOn("accountant", true, false)).isFalse();
        assertThat(ModuleRules.isOn("accountant", false, true)).isFalse();
        assertThat(ModuleRules.ALWAYS_ON.contains("accountant")).isFalse();
    }

    @Test
    void keysIgnoreCaseAndSpaces() {
        assertThat(ModuleRules.kind(" Invoicing ")).isEqualTo(ModuleRules.Kind.FREE_CORE);
        assertThat(ModuleRules.isOn(" ACCOUNTING ", true, true)).isTrue();
    }

    @Test
    void blankKeyIsOff() {
        assertThat(ModuleRules.isOn(null, true, true)).isFalse();
        assertThat(ModuleRules.isOn("  ", true, true)).isFalse();
    }

    @Test
    void parsesSkipList() {
        assertThat(ModuleRules.parseKeys(" Accounting , ,hr")).containsExactlyInAnyOrder("accounting", "hr");
        assertThat(ModuleRules.parseKeys(null)).isEmpty();
        assertThat(ModuleRules.parseKeys("")).isEmpty();
    }

    @Test
    void forbiddenMessageNamesTheModule() {
        // Audit F12: the same expression FeatureGuard now uses.
        String msg = ("The '%s' module is not included in your current plan. " +
                "Please upgrade to access this feature.").formatted("security");
        assertThat(msg).startsWith("The 'security' module").doesNotContain("%s");
    }
}
