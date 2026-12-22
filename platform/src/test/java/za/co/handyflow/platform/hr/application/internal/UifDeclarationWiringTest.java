package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins how the UIF declaration is wired: who may reach it, that it is never cached, that nothing is sent, and what the service guards. */
class UifDeclarationWiringTest {

    private static String src(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel));
    }

    private static int count(String s, String what) {
        int n = 0, i = 0;
        while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); }
        return n;
    }

    @Test
    void theFileAndItsCheckAreForPeopleWhoMayExportAndNeverCached() throws Exception {
        String c = src("api/UifDeclarationController.java");
        assertThat(count(c, "@PreAuthorize(EXPORT)") == 2).isTrue();
        assertThat(count(c, "@PreAuthorize(CONFIGURE)") == 1).isTrue();
        assertThat(count(c, "@PreAuthorize(READ)") == 1).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 2).isTrue();
        assertThat(c.contains("US_ASCII")).isTrue();
    }

    @Test
    void theFileIsATestFileUnlessLiveIsAskedFor() throws Exception {
        String c = src("api/UifDeclarationController.java");
        assertThat(c.contains("@RequestParam(defaultValue = \"false\") boolean live")).isTrue();
        assertThat(c.contains("service.build(TenantContext.getTenantIdAsObject(), id, false, fileNumber).check()")).isTrue();
    }

    @Test
    void theServiceNeedsSettingsAndFinalisedRunsAndNeverSendsOrLogs() throws Exception {
        String s = src("application/internal/UifDeclarationService.java");
        assertThat(s.contains("Enter the company's UIF reference number")).isTrue();
        assertThat(s.contains("if (!merge.allIssued(tenantId, emp201))")).isTrue();
        assertThat(s.contains("if (!st.set()) throw")).isTrue();
        assertThat(s.contains("!\"CANCELLED\".equals(r.getStatus())")).isTrue();
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("Mail") || s.contains("http") || s.contains("RestTemplate")).isFalse();
        assertThat(count(s, "tenantId.getValue().equals(e.getTenantId())") == 1).isTrue();
        assertThat(count(s, "WHERE tenant_id = ?") == 1).isTrue();
    }

    @Test
    void everyChangeToTheSettingsIsKeptWithAReason() throws Exception {
        String s = src("application/internal/UifDeclarationService.java");
        assertThat(s.contains("UifDeclarationRules.reasonProblem(req.reason())")).isTrue();
        assertThat(s.contains("INSERT INTO hr_uif_declaration_settings_history")).isTrue();
    }
}
