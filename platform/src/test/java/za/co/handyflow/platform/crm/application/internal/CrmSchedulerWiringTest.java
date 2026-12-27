package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Reads the source to check every CRM scheduled job runs on one server only, in South African time, and "today" is South African. */
class CrmSchedulerWiringTest {
    private static final Path CRM = Path.of("src/main/java/za/co/handyflow/platform/crm");

    private static String read(Path p) throws Exception { return Files.readString(p); }

    @Test
    void everyScheduledMethodHasTheJohannesburgZone() throws Exception {
        int seen = 0;
        try (var files = Files.walk(CRM)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = Pattern.compile("@Scheduled\\(([^)]*)\\)").matcher(read(f));
                while (m.find()) {
                    if (!m.group(1).contains("cron")) continue;   // every so many seconds, whatever the time of day
                    seen++;
                    assertThat(m.group(1)).as(f.getFileName() + " " + m.group(1)).contains("zone = \"Africa/Johannesburg\"");
                }
            }
        }
        assertThat(seen).isEqualTo(7);
    }

    @Test
    void everyScheduledMethodTakesTheLeaseWithItsOwnName() throws Exception {
        Set<String> names = new HashSet<>();
        int scheduled = 0;
        try (var files = Files.walk(CRM)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String s = read(f);
                int n = s.split("@Scheduled\\(", -1).length - 1;
                if (n == 0) continue;
                scheduled += n;
                assertThat(s).as(f.getFileName() + " needs the lease field").contains("private za.co.handyflow.platform.shared.SchedulerLease lease;");
                Matcher m = Pattern.compile("(?:lease\\.runExclusively\\(|SchedulerLease\\.run\\(lease, )\"(crm-[a-z-]+)\"").matcher(s);
                int locks = 0;
                while (m.find()) { locks++; assertThat(names.add(m.group(1))).as("lock name " + m.group(1) + " is used twice").isTrue(); }
                assertThat(locks).as(f.getFileName() + " locks").isEqualTo(n);
            }
        }
        assertThat(scheduled).isEqualTo(8);
        assertThat(names.size()).isEqualTo(8);
    }

    @Test
    void withoutTheLeaseBeanTheJobStillRuns() throws Exception {
        try (var files = Files.walk(CRM)) {
            for (Path f : files.filter(p -> p.toString().endsWith("Scheduler.java")).toList()) {
                String s = read(f);
                if (!s.contains("@Scheduled(")) continue;
                assertThat(s).as(f.getFileName() + " must still run when the lease is missing").contains("if (lease == null) {");
            }
        }
    }

    @Test
    void todayInTasksAndRemindersIsSouthAfricanNotTheServers() throws Exception {
        try (var files = Files.walk(CRM)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertThat(read(f).contains("LocalDate.now()")).as(f.getFileName() + " reads the server's date").isFalse();
            }
        }
    }
}
