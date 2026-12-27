package za.co.handyflow.platform.admin;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.admin.domain.model.AdminAuthority;
import za.co.handyflow.platform.admin.domain.model.AdminRole;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.admin.domain.model.AdminAuthority.*;

/** HandyFlow staff authorities: what each role holds, and that they stay out of reach of a company's own roles. */
class AdminAuthorityCatalogueTest {

    private static final Set<AdminAuthority> MONEY = Set.of(ADMIN_PRICING_MANAGE, ADMIN_PRICING_APPROVE, ADMIN_PLAN_MANAGE, ADMIN_INVOICE_MANAGE, ADMIN_DISCOUNT_MANAGE);

    @Test void theOwnerHoldsEverythingExceptTheSignInSteps() {
        assertThat(AdminRole.authoritiesOf("SUPERADMIN")).hasSize(AdminAuthority.values().length - 2)
                .doesNotContain(ADMIN_TWO_FACTOR_PENDING, ADMIN_PASSWORD_CHANGE_PENDING);
    }

    @Test void supportCannotChangePricesPlansOrInvoices() {
        assertThat(AdminRole.authoritiesOf("SUPPORT")).contains(ADMIN_TENANT_READ, ADMIN_TENANT_IMPERSONATE).doesNotContainAnyElementsOf(MONEY);
    }

    @Test void financeCannotChangePricesOrLookInsideACompany() {
        assertThat(AdminRole.authoritiesOf("FINANCE")).contains(ADMIN_INVOICE_MANAGE, ADMIN_DISCOUNT_MANAGE)
                .doesNotContain(ADMIN_PRICING_MANAGE, ADMIN_PLAN_MANAGE, ADMIN_TENANT_IMPERSONATE, ADMIN_STAFF_MANAGE);
    }

    @Test void commercialProposesPricesButDoesNotApproveThem() {
        assertThat(AdminRole.authoritiesOf("COMMERCIAL")).contains(ADMIN_PRICING_MANAGE, ADMIN_PLAN_MANAGE)
                .doesNotContain(ADMIN_PRICING_APPROVE, ADMIN_TENANT_IMPERSONATE, ADMIN_INVOICE_MANAGE, ADMIN_STAFF_MANAGE, ADMIN_EMERGENCY_APPROVE);
    }

    @Test void securityReadsTheLogsAndKeepsTheBreachesButNotTheBilling() {
        assertThat(AdminRole.authoritiesOf("SECURITY")).contains(ADMIN_AUDIT_READ, ADMIN_BREACH_MANAGE).doesNotContainAnyElementsOf(MONEY).doesNotContain(ADMIN_BILLING_READ);
    }

    @Test void onlyTheOwnerApprovesPrices() {
        for (AdminRole r : AdminRole.values()) if (r != AdminRole.SUPERADMIN) assertThat(AdminRole.authoritiesOf(r.name())).as(r.name()).doesNotContain(ADMIN_PRICING_APPROVE);
    }

    @Test void whoAsksForAnEmergencyIsNotTheRoleThatAgrees() {
        assertThat(AdminRole.authoritiesOf("SUPPORT")).doesNotContain(ADMIN_EMERGENCY_APPROVE);
        assertThat(AdminRole.authoritiesOf("SECURITY")).contains(ADMIN_EMERGENCY_APPROVE).doesNotContain(ADMIN_TENANT_IMPERSONATE);
    }

    @Test void readOnlyChangesNothing() {
        assertThat(AdminRole.authoritiesOf("READ_ONLY")).allMatch(a -> a.name().endsWith("_READ"));
    }

    @Test void anUnknownRoleHoldsNothing() {
        assertThat(AdminRole.authoritiesOf("superadmin")).isEmpty();
        assertThat(AdminRole.authoritiesOf(null)).isEmpty();
    }

    @Test void everyAuthorityHasMetadata() {
        assertThat(AdminAuthority.values()).allMatch(a -> !a.area().isBlank() && !a.description().isBlank() && a.sensitivity() != null);
    }

    @Test void noMigrationPutsAStaffAuthorityInTheCompanyPermissions() throws IOException {
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/db"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".sql")).toList()) {
                String sql = Files.readString(f);
                for (String name : AdminAuthority.names()) if (sql.contains("'" + name + "'")) found.add(f.getFileName() + ": " + name);
            }
        }
        assertThat(found).isEmpty();
    }

    @Test void noEndpointAsksForTheOldCatchAllRoleAndEveryStaffAuthorityExists() throws IOException {
        Pattern guard = Pattern.compile("(?m)^\\s*@PreAuthorize\\((.*)\\)\\s*$"), staff = Pattern.compile("'(ADMIN_[A-Z_]+)'");
        Set<String> wrong = new TreeSet<>(), used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher g = guard.matcher(Files.readString(f));
                while (g.find()) {
                    if (g.group(1).contains("SUPERADMIN")) wrong.add(f.getFileName().toString());
                    Matcher s = staff.matcher(g.group(1));
                    while (s.find()) used.add(s.group(1));
                }
            }
        }
        assertThat(wrong).isEmpty();
        assertThat(AdminAuthority.names()).containsAll(used);
        assertThat(used).as("an authority no endpoint uses is dead").containsAll(AdminAuthority.names());
    }
}
