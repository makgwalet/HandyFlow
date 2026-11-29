package za.co.handyflow.platform.ap.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Accounts payable dates a payment, the summary, the aging and the overdue sweep on the company's own day. */
class ApBusinessDayWiringTest {

    private static final String F = "src/main/java/za/co/handyflow/platform/ap/application/internal/ApService.java";

    @Test void serviceNeverReadsTheServerDay() throws IOException {
        assertFalse(Files.readString(Path.of(F)).contains("LocalDate.now("));
    }

    @Test void calendarIsFieldInjected() throws IOException {
        String s = Files.readString(Path.of(F));
        assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.BusinessCalendar calendar;"));
        assertTrue(s.contains("BusinessCalendar.todayOf(calendar, tenantId)"));
    }

    @Test void paymentAndItsJournalShareTheCompanyDay() throws IOException {
        String s = Files.readString(Path.of(F));
        assertTrue(s.contains("ref, batchId, paidBy, today(tenantId));"));
        assertTrue(s.contains("payment.getPaidOn(), \"Payment: \""));
    }

    @Test void summaryAndAgingUseTheCompanyDay() throws IOException {
        String s = Files.readString(Path.of(F));
        int a = s.indexOf("public ApSummaryResponse getSummary(");
        assertTrue(s.indexOf("LocalDate today     = today(tenantId);", a) > a);
        int b = s.indexOf("public ApAgingReportResponse getAgingReport(");
        assertTrue(s.indexOf("LocalDate today = today(tenantId);", b) > b);
    }

    @Test void overdueSweepFetchesWideThenJudgesEachBillOnItsOwnCompanyDay() throws IOException {
        String s = Files.readString(Path.of(F));
        int at = s.indexOf("public void markOverdueBills()");
        assertTrue(at > 0);
        String body = s.substring(at, s.indexOf("overdue.forEach", at));
        assertTrue(body.contains("ApPaymentRules.widestToday(java.time.Instant.now())"));
        assertTrue(s.contains("bill.markOverdue(today(bill.getTenantId()));"));
        assertTrue(body.contains(".filter(b -> b.getDueDate().isBefore(today(b.getTenantId())))"));
    }

    @Test void theOldPaymentFactoryStillWorksForExistingCallers() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/ap/domain/model/ApBillPayment.java"));
        assertTrue(s.contains("return of(tenantId, billId, amount, bankAccountId, reference, batchId, paidBy, LocalDate.now());"));
        assertTrue(s.contains("p.paidOn = paidOn != null ? paidOn : LocalDate.now();"));
    }

    private static final String DIR = "src/main/java/za/co/handyflow/platform/ap/application/internal/";

    @Test void schedulersCreditNotesAndBillResponsesUseTheCompanyDay() throws IOException {
        for (String f : new String[]{"ApBillDueSoonScheduler.java", "ApRecurringBillService.java", "ApCreditNoteService.java"}) {
            String s = Files.readString(Path.of(DIR + f));
            assertFalse(s.contains("LocalDate.now("), f);
            assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.BusinessCalendar calendar;"), f);
        }
        String due = Files.readString(Path.of(DIR + "ApBillDueSoonScheduler.java"));
        assertTrue(due.contains("ApPaymentRules.earliestToday(now), ApPaymentRules.widestToday(now).plusDays(daysBefore)"));
        assertTrue(due.contains("!b.getDueDate().isBefore(today) && !b.getDueDate().isAfter(today.plusDays(daysBefore))"));
        String rec = Files.readString(Path.of(DIR + "ApRecurringBillService.java"));
        assertTrue(rec.contains("today(t.getTenantId()).plusDays(t.getLeadDays())"));
        assertTrue(rec.contains("b.isOverdue(today(b.getTenantId())), b.daysUntilDue(today(b.getTenantId()))"));
        String cn = Files.readString(Path.of(DIR + "ApCreditNoteService.java"));
        assertTrue(cn.contains("req.creditDate() != null ? req.creditDate() : today(tenantId)"));
    }

    @Test void billOverloadsKeepTheOldBehaviourForExistingCallers() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/ap/domain/model/ApBill.java"));
        assertTrue(s.contains("public void markOverdue() { markOverdue(LocalDate.now()); }"));
        assertTrue(s.contains("public boolean isOverdue() { return isOverdue(LocalDate.now()); }"));
        assertTrue(s.contains("public int daysUntilDue() { return daysUntilDue(LocalDate.now()); }"));
    }
}
