package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins who may see the movement and pay worksheets (they hold race, gender and pay), that they are never cached, and what the queries filter on. */
class EquityMovementWiringTest {

    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void bothNeedSensitiveRecordsAndTheReportsRight() throws Exception {
        String c = src("api/EquityProfileController.java");
        assertThat(count(c, "hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')") == 3).isTrue();
    }

    @Test
    void payAlsoNeedsPayrollReadAndNeitherIsCached() throws Exception {
        String c = src("api/EquityProfileController.java");
        assertThat(count(c, "PayrollAccess).canRead(authentication)") == 1).isTrue();
        assertThat(count(c, ".header(\"Cache-Control\", \"no-store\")") == 2).isTrue();
    }

    @Test
    void queriesStayInTheTenantAndSkipDeletedPeople() throws Exception {
        String s = src("application/internal/EquityProfileService.java");
        assertThat(s.contains("WHERE tenant_id = ? AND deleted_at IS NULL AND \" + col + \" >= ? AND \" + col + \" <= ?")).isTrue();
        assertThat(s.contains("\"end_date\".equals(dateColumn) ? \"end_date\" : \"start_date\"")).isTrue();
        assertThat(count(s, "deleted_at IS NULL") >= 5).isTrue();
        assertThat(s.contains("if (bad != null) throw new IllegalArgumentException(bad)")).isTrue();
        assertThat(s.contains("log.")).isFalse();
    }

    @Test
    void theWorksheetsSayWhatTheyLeaveOut() throws Exception {
        String s = src("application/internal/EquityProfileService.java");
        assertThat(s.contains("Promotions are not shown")).isTrue();
        assertThat(s.contains("Allowances, benefits, bonuses and employer contributions are not included")).isTrue();
        assertThat(s.contains("A group of one person shows that person's pay.")).isTrue();
    }
}
