package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks: every path that issues an invoice from stored lines re-rates them to the issue day. */
class VatRerateWiringTest {
    private static String read(String f) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/" + f));
    }

    @Test void recurringInvoicesAreReRatedAndAPeriodThatSpansAChangeIsFlagged() throws Exception {
        String s = read("InvoicingScheduler.java");
        assertTrue(s.contains("vatRerate.rate(tenantId, sli.getVatRate(), schedule.getCreatedAt(), issueDay)"));
        assertTrue(s.contains("vatRerate.reviewNote(tenantId, invoiceNumber, periodStart, issueDay)"));
    }

    @Test void convertingAQuoteReRatesTheLinesAndTakesTheTotalsFromThem() throws Exception {
        String s = read("QuoteService.java");
        int convert = s.indexOf("public UUID convertToInvoice");
        String body = s.substring(convert, s.indexOf("invoiceRepository.save(invoice);", convert));
        assertTrue(body.contains("vatRerate.rate(tenantId, qli.getVatRate(), quote.getCreatedAt(), issueDay)"));
        assertTrue(body.contains("invoice.recalculateTotals();"));
    }

    @Test void theHoursInvoiceUsesTheCompanysRateNotThePlatformDefault() throws Exception {
        String s = read("RecurringScheduleService.java");
        assertTrue(s.contains("vatRerate.standardRate(tenantId, issueDay)"));
        assertTrue(s.contains("vatRerate.rate(tenantId, schedule.getHoursVatRate(), schedule.getCreatedAt(), issueDay)"));
    }

    @Test void theLookupUsesTheCompanysVatHistoryOnBothDays() throws Exception {
        String s = read("VatRerate.java");
        assertTrue(s.contains("vatSettings.treatment(tenantId, issueDate)"));
        assertTrue(s.contains("lineSetAt.atZone(BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate()"));
    }
}
