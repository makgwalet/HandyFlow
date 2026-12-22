package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Audit 3.12: HR and Payroll Bureau calculate with one calculator and the approved rules; the old one stays unused. */
class PayrollEnginesShareCalculatorTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(BASE + p)); }

    @Test
    void bothEnginesCallTheSameCalculatorAndHoldNoRates() throws IOException {
        for (String f : new String[]{"hr/application/internal/PayrollEngine.java", "payrollbureau/application/internal/PayrollBureauEngine.java"}) {
            String s = read(f);
            assertThat(s.contains("import za.co.handyflow.platform.shared.SarsPayeCalculator;")).as(f).isTrue();
            assertThat(s.contains("SarsPayeCalculator.calculate(")).as(f).isTrue();
            assertThat(s.contains("SarsPayrollCalculator")).as(f).isFalse();           // the old calculator with its own hard-coded rates
            assertThat(s.contains("new BigDecimal(\"")).as(f).isFalse();               // no rate or year figure in the engine
        }
    }

    @Test
    void theBureauTakesItsFiguresFromTheApprovedRulesAndRefusesAYearWithoutThem() throws IOException {
        String s = read("payrollbureau/application/internal/PayrollBureauEngine.java");
        assertThat(s.contains("StatutoryRulesProvider rulesProvider")).isTrue();
        assertThat(s.contains("\"NO_TAX_RULES\"")).isTrue();
    }

    @Test
    void theOldCalculatorIsDeprecatedAndNothingInTheApplicationUsesIt() throws IOException {
        assertThat(read("shared/SarsPayrollCalculator.java").contains("@Deprecated")).isTrue();
        try (Stream<Path> files = Files.walk(Paths.get(BASE))) {
            long users = files.filter(p -> p.toString().endsWith(".java") && !p.endsWith("shared/SarsPayrollCalculator.java"))
                    .filter(p -> {
                        try {
                            String t = Files.readString(p);
                            // a real use: constructing it, calling its static helpers, or importing it from another package
                            return t.contains("new SarsPayrollCalculator(") || t.contains("SarsPayrollCalculator.figuresFor")
                                    || t.contains("import za.co.handyflow.platform.shared.SarsPayrollCalculator;");
                        } catch (IOException e) { return true; }
                    }).count();
            assertThat(users == 0).isTrue();
        }
    }
}
