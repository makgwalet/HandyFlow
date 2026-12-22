package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The equity profile shows race, gender and disability, so it is sensitive; setting a level is for HR managers (audit 3.14). */
class EquityProfileWiringTest {

    private static String src(String p) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + p)); }

    @Test
    void theProfileNeedsSensitiveAccessAndTheReportsRight() throws IOException {
        String c = src("api/EquityProfileController.java");
        assertThat(c.contains("hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')")).isTrue();
    }

    @Test
    void settingLevelsIsForHrManagersAndIsAudited() throws IOException {
        String c = src("api/EquityProfileController.java");
        assertThat(c.split("@PreAuthorize\\(\"hasAuthority\\('HR_MANAGE'\\)\"\\)", -1).length - 1 == 2).isTrue();
        String s = src("application/internal/EquityProfileService.java");
        assertThat(s.contains("audit.record(tenantId, employeeId, \"OCCUPATIONAL_LEVEL\"")).isTrue();
        assertThat(s.contains("AND deleted_at IS NULL\", code, tenantId.getValue(), employeeId")).isTrue();
    }

    @Test
    void raceAndDisabilityAreReadThroughTheDecryptors() throws IOException {
        String s = src("application/internal/EquityProfileService.java");
        assertThat(s.contains("EncryptedStringConverter.decode(str(r.get(\"race\")))")).isTrue();
        assertThat(s.contains("EncryptedBooleanConverter.read(r.get(\"disability\"))")).isTrue();
    }

    @Test
    void thePeopleListCarriesNoSensitiveDetails() throws IOException {
        String s = src("application/internal/EquityProfileService.java");
        String m = s.substring(s.indexOf("public List<EquityDtos.Person> people("), s.indexOf("public void setLevel("));
        assertThat(m.contains("race")).isFalse();
        assertThat(m.contains("gender")).isFalse();
        assertThat(m.contains("disability")).isFalse();
    }

    @Test
    void onlyCurrentEmployeesAreCounted() throws IOException {
        String s = src("application/internal/EquityProfileService.java");
        assertThat(s.contains("start_date <= ? AND (end_date IS NULL OR end_date > ?)\", tenantId.getValue(), asOf, asOf);")).isTrue();
        assertThat(s.contains("deleted_at IS NULL")).isTrue();
    }

    @Test
    void theLevelColumnIsCheckedInTheDatabase() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1456__hr_occupational_level.sql"));
        assertThat(sql.contains("'TOP_MANAGEMENT','SENIOR_MANAGEMENT','PROFESSIONAL_MID','SKILLED_TECHNICAL','SEMI_SKILLED','UNSKILLED','TEMPORARY'")).isTrue();
    }
}
