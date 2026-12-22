package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins who may see the training report, what it reads, and that it holds no identity numbers. */
class TrainingReportWiringTest {

    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void bothEndpointsNeedTheSensitiveRightAndTheReportsRightAndAreNeverCached() throws Exception {
        String c = src("api/TrainingReportController.java");
        assertThat(c.contains("ACCESS = \"hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')\"")).isTrue();
        assertThat(count(c, "@PreAuthorize(ACCESS)") == 2).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 2).isTrue();
    }

    @Test
    void onlyAttendedCompletedOrFailedPeopleOnSessionsThatWentAheadInThisCompanyAreCounted() throws Exception {
        String s = src("application/internal/TrainingReportService.java");
        assertThat(count(s, "e.status IN ('ATTENDED','COMPLETED','FAILED')") == 1).isTrue();
        assertThat(count(s, "x.status IN ('ATTENDED','COMPLETED','FAILED')") == 1).isTrue();
        assertThat(s.contains("s.status <> 'CANCELLED'")).isTrue();
        assertThat(s.contains("WHERE e.tenant_id = ?")).isTrue();
        assertThat(s.contains("k.tenant_id = s.tenant_id")).isTrue();
        assertThat(s.contains("x.tenant_id = s.tenant_id")).isTrue();
        assertThat(s.contains("h.tenant_id = e.tenant_id")).isTrue();
        assertThat(s.contains("c.tenant_id = s.tenant_id")).isTrue();
        assertThat(count(s, "'Africa/Johannesburg'") == 2).isTrue();
        assertThat(s.contains("String bad = EquityRules.periodProblem(from, to);")).isTrue();
        assertThat(s.contains("if (bad != null) throw new IllegalArgumentException(bad);")).isTrue();
        assertThat(s.contains("EncryptedStringConverter.decode")).isTrue();
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("@Transactional(readOnly = true)")).isTrue();
    }

    @Test
    void noIdentityNumbersAreReadOrSent() throws Exception {
        String s = src("application/internal/TrainingReportService.java") + src("dto/TrainingReportDtos.java") + src("domain/model/TrainingReportRules.java");
        assertThat(s.toLowerCase().contains("id_number") || s.contains("idNumber") || s.toLowerCase().contains("passport")).isFalse();
        String d = src("dto/TrainingReportDtos.java");
        assertThat(d.contains("gender") || d.contains("race")).isFalse();
    }

    @Test
    void aCoursesListPriceIsNeverUsedAsACost() throws Exception {
        String s = src("application/internal/TrainingReportService.java");
        assertThat(s.matches("(?s).*\\bc\\.cost\\b(?!\\().*")).isFalse();
        assertThat(s.contains("c.duration_hours")).isTrue();
        assertThat(s.contains("training_session_costs")).isTrue();
    }
}
