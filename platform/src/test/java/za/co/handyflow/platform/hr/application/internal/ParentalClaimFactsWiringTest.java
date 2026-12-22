package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may download the claim fact sheet, that it never reaches a log or a cache, and that every query stays inside the company. */
class ParentalClaimFactsWiringTest {
    private static String hr(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test void onlyPeopleWithSensitiveReadHrManageAndPayrollReadMayDownloadAndNothingIsCached() throws Exception {
        String c = hr("api/ParentalClaimFactsController.java");
        assertThat(c.contains("hasAuthority('HR_SENSITIVE_READ') and hasAuthority('HR_MANAGE') and T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")).isTrue();
        assertThat(count(c, "@PreAuthorize(ACCESS)") == 1).isTrue();
        assertThat(count(c, "@GetMapping") == 1).isTrue();
        assertThat(c.contains("\"Cache-Control\", \"no-store\"")).isTrue();
        assertThat(c.contains("defaultValue = \"12\"")).isTrue();
        assertThat(c.contains("isAuthenticated()")).isFalse();
    }

    @Test void everyQueryIsForThisCompanyAndNothingIsLogged() throws Exception {
        String s = hr("application/internal/ParentalClaimFactsService.java");
        assertThat(count(s, "WHERE tenant_id = ?") == 2 && count(s, "WHERE p.tenant_id = ?") == 1).isTrue();
        assertThat(s.contains("r.id = p.pay_run_id AND r.tenant_id = p.tenant_id")).isTrue();
        assertThat(s.contains("tenantId.getValue().equals(x.getTenantId())")).isTrue();
        assertThat(count(s, "tenantId.getValue().equals(x.getTenantId())") == 2).isTrue();
        assertThat(s.contains("r.status IN ('FINALISED','COMPLETED')")).isTrue();
        assertThat(s.contains("leave_type IN ('MATERNITY','PATERNITY','PARENTAL')")).isTrue();
        assertThat(s.contains("status IN ('PENDING','APPROVED')")).isTrue();
        assertThat(s.contains("BusinessTime.sastToday()")).isTrue();
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("LocalDate.now()")).isFalse();
    }

    @Test void noFormLayoutOrEntitlementIsClaimedAndNoStatutoryFigureIsHeld() throws Exception {
        String r = hr("domain/model/ParentalClaimFactsRules.java");
        assertThat(r.contains("not the Department's form")).isTrue();
        assertThat(r.contains("No form layout, month count or entitlement is claimed here")).isTrue();
        assertThat(r.contains("MAX_MONTHS = 24") && r.contains("DEFAULT_MONTHS = 12")).isTrue();
        assertThat(r.matches("(?s).*\\b(17\\.12|238|1\\.00%|1%).*")).isFalse();
    }
}
