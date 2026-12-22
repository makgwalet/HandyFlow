package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins that pay run batching is off by default, applies to one calculation only, and never stops a run. */
class PayRunBatchingWiringTest {

    private static String read(String rel) throws Exception { return Files.readString(Path.of(rel)); }
    private static String hr(String rel) throws Exception { return read("src/main/java/za/co/handyflow/platform/hr/" + rel); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void theSettingIsOffByDefaultInTheCodeAndTheYaml() throws Exception {
        assertThat(hr("application/internal/PayRunWriteBatching.java").contains("${handyflow.hr.payrun-batch-size:0}")).isTrue();
        String y = read("src/main/resources/application.yaml");
        assertThat(y.contains("payrun-batch-size: ${HR_PAYRUN_BATCH_SIZE:0}")).isTrue();
    }

    @Test
    void itIsAppliedOnceAtTheStartOfCalculatingARunAndOnlyThere() throws Exception {
        String s = hr("application/internal/PayrollService.java");
        assertThat(count(s, "writeBatching.apply()") == 1).isTrue();
        int check = s.indexOf("PayRunWorkflowRules.checkCanPrepare(run.getStatus());");
        int apply = s.indexOf("writeBatching.apply()");
        int firstWrite = s.indexOf("payslipRepo.deleteAll(existing)");
        assertThat(check > 0 && apply > check && apply < firstWrite).isTrue();
        assertThat(s.contains("if (writeBatching != null) writeBatching.apply();")).isTrue();
        assertThat(s.contains("PayRunWriteBatching writeBatching;")).isTrue();
    }

    @Test
    void itChangesOnlyTheCurrentSessionAndFailsSoftly() throws Exception {
        String b = hr("application/internal/PayRunWriteBatching.java");
        assertThat(b.contains("setJdbcBatchSize(size)")).isTrue();
        assertThat(b.contains("catch (RuntimeException e)")).isTrue();
        assertThat(b.contains("if (size == 0) return 0;")).isTrue();
        assertThat(b.contains("PayRunBatchRules.effective(configured)")).isTrue();
        assertThat(b.contains("getMessage()")).isFalse();
    }

    @Test
    void noPlatformWideBatchSettingIsAdded() throws Exception {
        String y = read("src/main/resources/application.yaml");
        assertThat(y.contains("jdbc.batch_size") || y.contains("batch_size:")).isFalse();
        assertThat(y.contains("order_inserts") || y.contains("order_updates")).isFalse();
    }
}
