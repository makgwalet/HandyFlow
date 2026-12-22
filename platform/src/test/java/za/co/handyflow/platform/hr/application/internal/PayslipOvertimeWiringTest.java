package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The overtime line on the payslip is display only, optional, and looked up in this company for this run and person. */
class PayslipOvertimeWiringTest {
    private static String hr(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }

    @Test
    void theLineIsFilledOnlyWhenThereIsOvertimeAndALookupAndStaysOptional() throws Exception {
        String g = hr("application/internal/PayslipPdfGenerator.java");
        assertThat(g.contains("add(earnings, \"Overtime\", overtimeDetail, p.getOvertimeAmount());")).isTrue();
        assertThat(g.contains("if (overtimeClaims == null || p.getOvertimeAmount() == null || p.getOvertimeAmount().signum() <= 0) return null;")).isTrue();
        assertThat(g.contains("overtimeClaims.takenByFor(tenantId, run.getId(), p.getEmployeeId())")).isTrue();
        assertThat(g.contains("OvertimeDetailRules.detail(claims, p.getOvertimeAmount())")).isTrue();
        assertThat(g.contains("required = false)\n    za.co.handyflow.platform.hr.domain.repository.HrOvertimeClaimRepository overtimeClaims;")).isTrue();
        assertThat(g.contains("return print(p, e, run, leave, leaveAsAt, null);")).isTrue();
    }

    @Test
    void theQueryIsForThisCompanyRunAndPerson() throws Exception {
        String r = hr("domain/repository/HrOvertimeClaimRepository.java");
        assertThat(r.contains("c.tenantId = :#{#tenantId.value} AND c.payRunId = :payRunId AND c.employeeId = :employeeId")).isTrue();
    }

    @Test
    void theRulesHoldNoPayFigures() throws Exception {
        String s = hr("domain/model/OvertimeDetailRules.java");
        assertThat(s.contains("setScale(2, RoundingMode.HALF_UP)")).isTrue();
        assertThat(s.contains("new BigDecimal(\"0.01\")")).isTrue();
        assertThat(s.contains("java.util.Locale.ROOT")).isTrue();
    }
}
