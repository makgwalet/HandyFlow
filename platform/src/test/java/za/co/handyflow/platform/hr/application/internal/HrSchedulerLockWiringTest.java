package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every scheduled HR job takes the shared database lease, so a second server cannot repeat it (audit 3.15). */
class HrSchedulerLockWiringTest {

    private static final Path DIR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static List<Path> scheduled() throws IOException {
        try (Stream<Path> s = Files.walk(DIR)) {
            return s.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try { return Files.readString(p).contains("@Scheduled"); } catch (IOException e) { throw new RuntimeException(e); }
            }).toList();
        }
    }

    @Test
    void thereAreScheduledJobsToCheck() throws IOException {
        assertThat(scheduled().size() >= 8).isTrue();
    }

    @Test
    void everyScheduledJobRunsThroughTheLease() throws IOException {
        for (Path p : scheduled()) {
            String s = Files.readString(p);
            assertThat(s.contains("lease.runExclusively(\"hr-")).as(p.getFileName() + " takes the lease").isTrue();
            assertThat(s.contains("private final SchedulerLease lease;")).as(p.getFileName() + " has the lease").isTrue();
        }
    }

    @Test
    void lockNamesAreDistinct() throws IOException {
        Set<String> names = new HashSet<>();
        for (Path p : scheduled()) {
            String s = Files.readString(p);
            int i = s.indexOf("runExclusively(\"") + "runExclusively(\"".length();
            String name = s.substring(i, s.indexOf('"', i));
            assertThat(names.add(name)).as("lock name " + name + " used once").isTrue();
        }
    }

    @Test
    void theNotificationSwitchStillStopsTheJobBeforeItTakesTheLease() throws IOException {
        String s = Files.readString(DIR.resolve("application/internal/LeaveReminderScheduler.java"));
        assertThat(s.indexOf("if (!notificationsEnabled) return;") < s.indexOf("lease.runExclusively")).isTrue();
    }
}
