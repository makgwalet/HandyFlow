package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A new employee or a pay change never stores "BI_WEEKLY"; employee create no longer uses reflection (audit loose ends). */
class PayFrequencyWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void theServerNormalisesTheFrequencyOnCreateAndOnAChange() throws IOException {
        String base = "src/main/java/za/co/handyflow/platform/hr/application/internal/";
        assertThat(read(base + "HrService.java").contains("req.grossSalary(), EmployeeChangeRules.normaliseFrequency(req.payFrequency()));")).isTrue();
        assertThat(read(base + "EmployeeChangeService.java").contains("EmployeeChangeRules.normaliseFrequency(req.payFrequency())")).isTrue();
    }

    @Test
    void noHrServiceCodeUsesReflection() throws IOException {
        String s = read("src/main/java/za/co/handyflow/platform/hr/application/internal/HrService.java");
        assertThat(s.contains("java.lang.reflect")).isFalse();
        assertThat(s.contains("setAccessible")).isFalse();
        assertThat(s.contains("applyOptionalFields")).isFalse();
    }

    @Test
    void theScreensOfferFortnightlyNotBiWeekly() throws IOException {
        for (String f : new String[]{"EmployeeChanges.tsx", "EmployeesTab.tsx", "EmployeeRegistrationPage.tsx"}) {
            String s = read("../handyflow-web/src/pages/hr/" + f);
            assertThat(s.contains("BI_WEEKLY")).as(f).isFalse();
            assertThat(s.contains("FORTNIGHTLY")).as(f).isTrue();
        }
    }
}
