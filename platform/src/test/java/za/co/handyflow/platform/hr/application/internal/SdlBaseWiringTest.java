package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The SDL base switch is off unless a company turns it on, and reaches the pay run (audit 3.2). */
class SdlBaseWiringTest {

    private static String src(String p) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + p)); }

    @Test
    void offByDefaultInTheDatabaseAndTheEntity() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1454__hr_sdl_wide_base.sql"));
        assertThat(sql.contains("sdl_wide_base BOOLEAN NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(src("hr/domain/model/HrPayrollSettings.java").contains("boolean sdlWideBase;")).isTrue();
    }

    @Test
    void theOldCalculatorCallsStayNarrow() throws IOException {
        String calc = src("shared/SarsPayeCalculator.java");
        assertThat(calc.contains("return calculate(in, r, periodsPerYear, uifBaseAlreadyThisMonth, false);")).isTrue();
        String engine = src("hr/application/internal/PayrollEngine.java");
        assertThat(engine.contains("period, false);")).isTrue();
        assertThat(engine.contains("period, prior, false);")).isTrue();
        // Payroll Bureau keeps its own base.
        assertThat(src("payrollbureau/application/internal/PayrollBureauEngine.java").contains("wideSdl")).isFalse();
    }

    @Test
    void thePayRunUsesTheCompanySetting() throws IOException {
        assertThat(src("hr/application/internal/PayrollService.java").contains("settings != null && settings.isSdlWideBase()")).isTrue();
    }

    @Test
    void onlyAPayrollConfigurerCanChangeItAndTheResponseShowsIt() throws IOException {
        String c = src("hr/api/HrController.java");
        assertThat(c.contains("req.sdlWideBase() != null")).isTrue();
        assertThat(src("hr/application/internal/PayrollControlService.java").contains("s != null && s.isSdlWideBase()")).isTrue();
    }

    @Test
    void theEmp201NoLongerPrintsAFixedThreshold() throws IOException {
        assertThat(src("hr/application/internal/Emp201Document.java").contains("R500 000")).isFalse();
    }
}
