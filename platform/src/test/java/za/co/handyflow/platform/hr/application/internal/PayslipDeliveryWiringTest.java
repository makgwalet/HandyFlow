package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins who may e-mail or pack payslips, that it is off by default and for finalised runs only, and what the log keeps. */
class PayslipDeliveryWiringTest {

    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static String sql() throws Exception { return Files.readString(Path.of("src/main/resources/db/migration/V1466__hr_payslip_delivery.sql")); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void sendingStatusAndPackNeedTheExportRightAndSettingsNeedConfigure() throws Exception {
        String c = src("api/PayslipDeliveryController.java");
        assertThat(count(c, "@PreAuthorize(EXPORT)") == 3).isTrue();
        assertThat(count(c, "@PreAuthorize(CONFIGURE)") == 1).isTrue();
        assertThat(count(c, "@PreAuthorize(READ)") == 1).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 2).isTrue();
        assertThat(c.contains("@RequestParam(defaultValue = \"false\") boolean resend")).isTrue();
    }

    @Test
    void itIsOffByDefaultAndOnlyForFinalisedRuns() throws Exception {
        assertThat(sql().contains("email_enabled BOOLEAN   NOT NULL DEFAULT FALSE")).isTrue();
        String s = src("application/internal/PayslipDeliveryService.java");
        assertThat(s.contains("if (!settings(tenantId).emailEnabled()) throw new IllegalStateException")).isTrue();
        assertThat(s.contains("if (!PayRunWorkflowRules.isIssued(run.getStatus())) throw new IllegalStateException")).isTrue();
        assertThat(count(s, "issuedRun(tenantId, payRunId)") == 3).isTrue();
        assertThat(s.contains("PayslipDeliveryRules.reasonProblem(req.reason())")).isTrue();
        assertThat(s.contains("INSERT INTO hr_payslip_delivery_settings_history")).isTrue();
    }

    @Test
    void everyAttemptIsLoggedAndTheLogHoldsNoServerMessage() throws Exception {
        String s = src("application/internal/PayslipDeliveryService.java");
        assertThat(s.contains("\"SENT\", null, by)")).isTrue();
        assertThat(s.contains("\"FAILED\", PayslipDeliveryRules.failureDetail(ex), by)")).isTrue();
        assertThat(s.contains("ex.getMessage()") || s.contains("e.getMessage()")).isFalse();
        assertThat(s.contains("@Transactional\n    public PayslipDeliveryDtos.SendResult send")).isFalse();
        assertThat(sql().contains("BEFORE UPDATE OR DELETE ON hr_payslip_email_log")).isTrue();
        assertThat(sql().contains("status IN ('SENT','FAILED')")).isTrue();
    }

    @Test
    void everyReadStaysInTheTenant() throws Exception {
        String s = src("application/internal/PayslipDeliveryService.java");
        assertThat(count(s, "tenantId.getValue().equals(e.getTenantId())") == 1).isTrue();
        assertThat(s.contains("payRuns.findByTenantAndId(tenantId, payRunId)")).isTrue();
        assertThat(count(s, "WHERE tenant_id = ?") == 2).isTrue();
        assertThat(s.contains("s.tenant_id = l.tenant_id") || s.contains("s.tenant_id = l.tenant_id".replace("s.tenant_id", "s.tenant_id"))).isTrue();
    }

    @Test
    void batchesAndTheLimitOnPacksAreEnforced() throws Exception {
        String s = src("application/internal/PayslipDeliveryService.java");
        assertThat(s.contains("tried >= PayslipDeliveryRules.BATCH")).isTrue();
        assertThat(s.contains("slips.size() > PayslipDeliveryRules.PACK_LIMIT")).isTrue();
        assertThat(s.contains("PayslipDeliveryRules.packEntry(")).isTrue();
        assertThat(s.contains("@Transactional(readOnly = true)\n    public byte[] pack")).isTrue();
        assertThat(s.contains("@Transactional(readOnly = true)\n    public PayslipDeliveryDtos.Status status")).isTrue();
    }
}
