package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The UIF worksheet holds ID numbers: it is for payroll exporters, only after the runs are final, and never cached (audit 3.14). */
class UifWorksheetWiringTest {

    private static String src(String p) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + p)); }

    @Test
    void onlyPayrollExportersMayDownloadItAndItIsNotCached() throws IOException {
        String c = src("api/UifWorksheetController.java");
        assertThat(c.contains("PayrollAccess).canExport(authentication)")).isTrue();
        assertThat(c.contains(".header(\"Cache-Control\", \"no-store\")")).isTrue();
        assertThat(c.contains("attachment; filename=")).isTrue();
    }

    @Test
    void itWaitsForEveryRunToBeFinalAndIgnoresCancelledRuns() throws IOException {
        String s = src("application/internal/UifWorksheetService.java");
        assertThat(s.indexOf("merge.allIssued(tenantId, emp201)") > 0).isTrue();
        assertThat(s.contains("!\"CANCELLED\".equals(r.getStatus())")).isTrue();
        assertThat(s.contains("tenantId.getValue().equals(e.getTenantId())")).isTrue();
        assertThat(s.contains("returns.findByTenantAndId(tenantId, emp201Id)")).isTrue();
    }

    @Test
    void theSensitiveDetailsAreNeverLogged() throws IOException {
        String s = src("application/internal/UifWorksheetService.java") + src("api/UifWorksheetController.java");
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("@Slf4j")).isFalse();
    }
}
