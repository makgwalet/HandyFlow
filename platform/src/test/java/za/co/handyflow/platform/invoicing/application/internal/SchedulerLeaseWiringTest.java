package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: every nightly invoicing sweep takes the database lease, so two instances never run the same sweep. */
class SchedulerLeaseWiringTest {

    private static final String DIR = "src/main/java/za/co/handyflow/platform/invoicing/application/internal/";

    @Test void everyScheduledMethodRunsInsideTheLease() throws IOException {
        String s = Files.readString(Path.of(DIR + "InvoicingScheduler.java"));
        Matcher m = Pattern.compile("@Scheduled\\([^)]*\\)\\s+void (\\w+)\\(\\) \\{\\s+exclusively\\(\"(inv-[a-z-]+)\"").matcher(s);
        int found = 0;
        java.util.Set<String> names = new java.util.HashSet<>();
        while (m.find()) { found++; names.add(m.group(2)); }
        assertEquals(count(s, "@Scheduled("), found, "every @Scheduled method must start with exclusively(...)");
        assertEquals(found, names.size(), "each sweep has its own lock name");
        assertEquals(4, found);
    }

    @Test void theQuoteExpirySweepStillRunsInOneTransactionInsideTheLease() throws IOException {
        String s = Files.readString(Path.of(DIR + "InvoicingScheduler.java"));
        assertTrue(s.contains("exclusively(\"inv-expire-quotes\", () -> tx.executeWithoutResult(st -> expireOverdueQuotesNow()));"));
    }

    @Test void withoutALeaseBeanTheSweepJustRuns() throws IOException {
        String s = Files.readString(Path.of(DIR + "InvoicingScheduler.java"));
        assertTrue(s.contains("if (lease == null) task.run();"));
        assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.SchedulerLease lease;"));
    }

    @Test void theAccountingSweepsAlreadyTakeTheLease() throws IOException {
        String base = "src/main/java/za/co/handyflow/platform/accounting/application/internal/";
        String n = Files.readString(Path.of(base + "AccountingNotificationScheduler.java"));
        assertEquals(4, count(n, "    @Scheduled(cron"));
        assertEquals(4, count(n, "lease.runExclusively("));
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) n++;
        return n;
    }

    @Test void overdueAndEscalationSweepsJudgeEachCompanyOnItsOwnDay() throws IOException {
        String s = Files.readString(Path.of(DIR + "InvoicingScheduler.java"));
        assertFalse(s.contains("LocalDate.now("), "no sweep may read the server's day");
        assertTrue(s.contains(".filter(i -> i.getDueDate().isBefore(today(i.getTenantId())))"));
        assertTrue(s.contains("markOverdueAndMaybeEscalate(invoice, today(invoice.getTenantId()))"));
        assertTrue(s.contains("if (!RecurringQueueRules.overdue(e.scheduledFor(), companyToday, maxDelayDays)) continue;"));
        assertTrue(s.contains("RecurringQueueRules.latestPossibleToday(Instant.now())"));
    }
}
