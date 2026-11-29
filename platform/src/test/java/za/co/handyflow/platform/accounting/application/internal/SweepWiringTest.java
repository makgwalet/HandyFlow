package za.co.handyflow.platform.accounting.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks for audit section 6, item 9: scheduler leases, SAST "today", and reports added up in the database. Run from the platform folder. */
class SweepWiringTest {

    private static final Path ACCOUNTING = Path.of("src/main/java/za/co/handyflow/platform/accounting");

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.walk(ACCOUNTING)) { return s.filter(p -> p.toString().endsWith(".java")).toList(); }
    }

    @Test void everyScheduledSweepRunsOnOneInstanceAtATimeInSouthAfricanTime() throws IOException {
        Set<String> locks = new HashSet<>();
        int sweeps = 0;
        for (Path p : sources()) {
            String src = Files.readString(p);
            Matcher m = Pattern.compile("@Scheduled\\(([^)]*)\\)").matcher(src);
            while (m.find()) {
                sweeps++;
                String args = m.group(1);
                assertTrue(args.contains("zone = ") && (args.contains("Africa/Johannesburg") || args.contains("SAST")),
                        p.getFileName() + " has a @Scheduled without the South African zone: " + args);
            }
            if (src.contains("@Scheduled(")) {
                assertTrue(src.contains("lease.runExclusively("), p.getFileName() + " runs a sweep without a lease");
                Matcher l = Pattern.compile("lease\\.runExclusively\\(\"([^\"]+)\"").matcher(src);
                int n = 0;
                while (l.find()) { n++; assertTrue(locks.add(l.group(1)), "lock name used twice: " + l.group(1)); }
                int scheduled = (int) Pattern.compile("@Scheduled\\(").matcher(src).results().count();
                assertEquals(scheduled, n, p.getFileName() + ": every @Scheduled needs its own lease");
            }
        }
        assertEquals(6, sweeps, "the accounting module has six scheduled sweeps; if one was added, give it a lease and update this count");
    }

    @Test void theServerClockIsNotUsedAnywhereInAccounting() throws IOException {
        for (Path p : sources()) {
            String src = Files.readString(p);
            assertFalse(src.contains("LocalDate.now()"), p.getFileName() + " reads the server's date; use AccountingClock");
            assertFalse(src.contains("LocalDateTime.now()"), p.getFileName() + " reads the server's time");
            assertFalse(src.contains("ZoneId.systemDefault()"), p.getFileName() + " uses the server's zone");
        }
    }

    @Test void theSweepsAskForTheSouthAfricanDay() throws IOException {
        for (String f : new String[] {"AccountingNotificationScheduler", "RecurringJournalScheduler"}) {
            String src = Files.readString(ACCOUNTING.resolve("application/internal/" + f + ".java"));
            assertTrue(src.contains("acctClock.platformToday()"), f);
        }
        String clock = Files.readString(ACCOUNTING.resolve("application/internal/AccountingClock.java"));
        assertTrue(clock.contains("BusinessTime.DEFAULT_ZONE"));
        assertTrue(clock.contains("calendar.today(tenantId)"));
    }

    @Test void reportsAreAddedUpInTheDatabaseNotInMemory() throws IOException {
        String svc = Files.readString(ACCOUNTING.resolve("application/internal/AccountingService.java"));
        int loads = (int) Pattern.compile("journalRepo\\.findPosted(InRange|UpTo)\\(").matcher(svc).results().count();
        assertEquals(1, loads, "only the bank-match candidates (a date window around one statement line) may still load whole journals");
        for (String call : new String[] {"aggregates().sumsByAccount(", "aggregates().positionGroups(", "aggregates().monthly(", "aggregates().accountLines("}) {
            assertTrue(svc.contains(call), "AccountingService no longer uses " + call);
        }
        String sql = Files.readString(ACCOUNTING.resolve("application/internal/LedgerAggregates.java"));
        assertTrue(sql.contains("e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL"), "the books are POSTED and REVERSED, not deleted");
        assertEquals(4L, Pattern.compile("e\\.tenant_id = \\?").matcher(sql).results().count(), "every query filters on the tenant");
    }

    @Test void theMonthlySummaryMakesOneQueryNotOnePerMonth() throws IOException {
        String svc = Files.readString(ACCOUNTING.resolve("application/internal/AccountingService.java"));
        int start = svc.indexOf("public List<MonthlySummaryResponse> getMonthlySummary(");
        String body = svc.substring(start, svc.indexOf("// ── Email notifications", start));
        assertEquals(1L, Pattern.compile("aggregates\\(\\)\\.monthly\\(").matcher(body).results().count());
        assertFalse(body.contains("findAllActive(tenantId)\n                    .stream()"), "the chart of accounts is read once, outside the month loop");
    }
}
