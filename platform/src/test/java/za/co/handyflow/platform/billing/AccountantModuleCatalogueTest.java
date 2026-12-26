package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Accountant as a paid module (patch 1025, migration V1513). Source-text checks of the migration; the rules themselves are in ModuleRulesTest. */
class AccountantModuleCatalogueTest {

    private static String sql() throws Exception {
        return Files.readString(Path.of("src/main/resources/db/migration/V1513__accountant_paid_module.sql")).replaceAll("(?m)--.*$", "");
    }

    @Test void theCatalogueRowExistsWithAPriceOfZeroAndNeverOverwritesAnEarlierRow() throws Exception {
        String m = sql();
        assertThat(m.contains("INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)")).isTrue();
        assertThat(m.contains("VALUES ('accountant', 'Accountant',")).isTrue();
        assertThat(m.contains("0, 'Briefcase', 'FINANCE', 216, true)")).isTrue();
        assertThat(m.contains("ON CONFLICT (key) DO NOTHING")).isTrue();
        assertThat(m.contains("UPDATE module_catalogue") || m.contains("DELETE FROM") || m.contains("DROP ")).isFalse();
    }

    @Test void everyPracticeAlreadyUsingItKeepsItAndNoOneElseIsGivenIt() throws Exception {
        String m = sql();
        assertThat(m.contains("INSERT INTO tenant_modules (tenant_id, module_key, status)")).isTrue();
        assertThat(m.contains("SELECT DISTINCT u.tenant_id, 'accountant', 'ACTIVE'")).isTrue();
        assertThat(m.contains("FROM (SELECT tenant_id FROM accountant_profiles UNION SELECT tenant_id FROM acc_clients) u")).isTrue();
        assertThat(m.contains("WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = u.tenant_id)")).isTrue();
        assertThat(m.contains("ON CONFLICT (tenant_id, module_key) DO NOTHING")).isTrue();
        assertThat(m.contains("'TRIAL'")).isFalse();
        assertThat(m.contains("CROSS JOIN")).isFalse();
    }

    @Test void thePortalStaysOutsideTheGuardAndTheStaffPathsAreCovered() throws Exception {
        String p = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/billing/config/ModuleEntitlementPaths.java"));
        assertThat(p.contains("PREFIX_TO_MODULE.put(\"/api/v1/accountant/\", \"accountant\");")).isTrue();
        assertThat(za.co.handyflow.platform.billing.config.ModuleEntitlementPaths.moduleFor("/api/v1/accountant/portal/me")).isEmpty();
        assertThat(p.contains("Set.of(\"projects\", \"auditor\", \"ap\")")).isTrue();
        String r = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/billing/ModuleRules.java"));
        assertThat(r.contains("\"ap\", \"projects\", \"auditor\");")).isTrue();
    }
}
