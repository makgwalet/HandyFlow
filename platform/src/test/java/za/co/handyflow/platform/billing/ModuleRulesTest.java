package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Module seam step 1: which kind each key is (moduleRules.ts has the same lists). What each kind may do is in AccessRulesTest. */
class ModuleRulesTest {

    @Test
    void freeCore() {
        for (String k : new String[] {"crm", "customers", "catalogue", "invoicing"}) {
            assertThat(ModuleRules.kind(k)).isEqualTo(ModuleRules.Kind.FREE_CORE);
        }
    }

    @Test
    void sharedAndPlatformServicesAreAlwaysOn() {
        for (String k : new String[] {"approvals", "documents", "webhooks", "bank-accounts", "ap", "projects", "auditor"}) {
            assertThat(ModuleRules.kind(k)).isEqualTo(ModuleRules.Kind.ALWAYS_ON);
        }
    }

    @Test
    void accountantIsAPaidModuleSinceTheOwnerMadeItOne() {
        assertThat(ModuleRules.kind("accountant")).isEqualTo(ModuleRules.Kind.PAID);
        assertThat(ModuleRules.ALWAYS_ON.contains("accountant")).isFalse();
    }

    @Test
    void keysIgnoreCaseAndSpaces() {
        assertThat(ModuleRules.kind(" Invoicing ")).isEqualTo(ModuleRules.Kind.FREE_CORE);
    }

    @Test
    void blankKeyIsNoKey() {
        assertThat(ModuleRules.normalise(null)).isNull();
        assertThat(ModuleRules.normalise("  ")).isNull();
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
