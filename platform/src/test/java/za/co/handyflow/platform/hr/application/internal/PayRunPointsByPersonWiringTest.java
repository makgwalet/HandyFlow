package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pay run points kept with the person: the same access as the other points, only this company's, and the calculation labels people the same way. */
class PayRunPointsByPersonWiringTest {
    private static String hr(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test void theEndpointNeedsTheSameRightAsTheOtherPointsAndIsNotCached() throws Exception {
        String c = hr("api/HrController.java");
        int at = c.indexOf("@GetMapping(\"/pay-runs/{id}/warnings/by-person\")");
        assertThat(at > 0).isTrue();
        String block = c.substring(at, c.indexOf("@PostMapping(\"/pay-runs/{id}/approve\")"));
        assertThat(block.contains("PayrollAccess).canReview(authentication)")).isTrue();
        assertThat(block.contains("\"Cache-Control\", \"no-store\"")).isTrue();
        assertThat(block.contains("TenantContext.getTenantIdAsObject()")).isTrue();
    }

    @Test void theStoreKeepsThePersonAndEveryReadIsForThisCompany() throws Exception {
        String s = hr("application/internal/PayRunWarningStore.java");
        assertThat(s.contains("INSERT INTO hr_pay_run_warnings (tenant_id, pay_run_id, position, message, employee_id) VALUES (?, ?, ?, ?, ?)")).isTrue();
        assertThat(s.contains("PayRunPointRules.employeeFor(w, labels)")).isTrue();
        assertThat(s.contains("WHERE tenant_id = ? AND pay_run_id = ? AND employee_id IS NOT NULL ORDER BY position")).isTrue();
        assertThat(count(s, "tenant_id = ? AND pay_run_id = ?") == 3).isTrue();
        assertThat(s.contains("replace(tenantId, runId, warnings, Map.of())")).isTrue();
        assertThat(s.contains("log.")).isFalse();
    }

    @Test void theCalculationLabelsPeopleTheSameWayItWritesThePoints() throws Exception {
        String p = hr("application/internal/PayrollService.java");
        assertThat(count(p, "PayRunPointRules.label(") == 3).isTrue();
        assertThat(p.contains("warningStore.replace(tenantId, run.getId(), warnings, pointLabels);")).isTrue();
        assertThat(p.contains("String who = PayRunPointRules.label(emp.getFullName(), emp.getEmployeeNumber());")).isTrue();
        assertThat(p.contains("payRunRepo.findByTenantAndId(tenantId, payRunId)")).isTrue();
        assertThat(p.contains("getRunPointsByPerson(TenantId tenantId, UUID payRunId)")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1470__hr_pay_run_warnings_employee.sql"));
        assertThat(m.contains("ADD COLUMN IF NOT EXISTS employee_id UUID;")).isTrue();
    }
}
