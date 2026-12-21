package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Source checks for the South African clock in HR and for the "who loses payroll access" report. */
class HrClockAndAccessWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String file) throws IOException { return Files.readString(HR.resolve(file)); }

    private static int count(String text, String part) { return text.split(java.util.regex.Pattern.quote(part), -1).length - 1; }

    @Test
    void noHrCodeReadsTheServersOwnDate() throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.walk(HR)) { files = s.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList()); }
        assertThat(files.size() > 100).isTrue();
        for (Path f : files) {
            String text = Files.readString(f);
            assertThat(text.contains("LocalDate.now()")).as(f.toString()).isFalse();
            assertThat(text.contains("LocalDateTime.now()")).as(f.toString()).isFalse();
        }
        assertThat(read("application/internal/PayrollAccess.java")).contains("BusinessTime.sastToday()");
        assertThat(read("application/internal/LeaveService.java")).contains("BusinessTime.sastToday()");
        assertThat(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/shared/BusinessTime.java"))).contains("LocalDate.now(DEFAULT_ZONE)");
    }

    @Test
    void theAccessEndingReportIsPerCompanyAndForPayrollAdminsOnly() throws IOException {
        String svc = read("application/internal/PayrollControlService.java");
        int at = svc.indexOf("public PayrollAccessEndingResponse accessEnding(");
        assertThat(at).isGreaterThan(0);
        String m = svc.substring(at, svc.indexOf("// ── Helpers", at));
        assertThat(m).contains("r.tenant_id = ?").contains("p.name = 'USER_UPDATE'").contains("PayrollAccess.losesWhenLegacyEnds(held.get(id))").contains("if (loses.isEmpty()) continue;")
                .contains("BusinessTime.sastToday()").contains("tenantId.getValue()");
        assertThat(count(m, "tenant_id = ?")).isEqualTo(1);
        String c = read("api/HrController.java");
        int g = c.indexOf("\"/payroll/access-ending\"");
        assertThat(g).isGreaterThan(0);
        assertThat(c.substring(g, g + 420)).contains("PayrollAccess).canConfigure(authentication)").contains("payrollControlService.accessEnding(");
    }
}
