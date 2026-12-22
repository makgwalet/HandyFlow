package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins who may see the Compensation Fund worksheet, what it reads, and that no maximum is held in the code. */
class CoidaEarningsWiringTest {

    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void bothEndpointsNeedTheExportRightAndAreNeverCached() throws Exception {
        String c = src("api/CoidaEarningsController.java");
        assertThat(count(c, "@PreAuthorize(EXPORT)") == 2).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 2).isTrue();
        assertThat(count(c, "@RequestParam BigDecimal maximum") == 2).isTrue();
        assertThat(c.contains("defaultValue")).isFalse();
    }

    @Test
    void onlyFinalisedAndCompletedRunsPaidInThePeriodCountInTheTenant() throws Exception {
        String s = src("application/internal/CoidaEarningsService.java");
        assertThat(count(s, "r.status IN ('FINALISED','COMPLETED') AND r.pay_date BETWEEN ? AND ?") == 2).isTrue();
        assertThat(count(s, "WHERE p.tenant_id = ?") == 2).isTrue();
        assertThat(count(s, "r.tenant_id = p.tenant_id") == 2).isTrue();
        assertThat(s.contains("tenantId.getValue().equals(e.getTenantId())")).isTrue();
        assertThat(s.contains("log.")).isFalse();
    }

    @Test
    void theScreenAnswerCarriesNoIdNumbers() throws Exception {
        String d = src("dto/CoidaEarningsDtos.java");
        assertThat(d.contains("idNumber") || d.contains("passport")).isFalse();
    }

    @Test
    void noMaximumIsHeldInTheCode() throws Exception {
        String r = src("domain/model/CoidaEarningsRules.java");
        assertThat(r.matches("(?s).*\\b[56]\\d{5}\\b.*")).isFalse();
        assertThat(r.contains("MAX_CAP = new BigDecimal(\"100000000\")")).isTrue();
    }
}
