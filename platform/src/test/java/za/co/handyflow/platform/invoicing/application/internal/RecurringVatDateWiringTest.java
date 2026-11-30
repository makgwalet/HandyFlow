package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Source-scan checks: a recurring schedule's lines take their VAT rate from the company's VAT status like every other
 * document line, and an invoice issued on any path gets its due date from the company's business day, not the server's.
 */
class RecurringVatDateWiringTest {

    private static final String DIR = "src/main/java/za/co/handyflow/platform/invoicing/application/internal/";

    private static String read(String file) throws IOException { return Files.readString(Path.of(DIR + file)); }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) n++;
        return n;
    }

    @Test void aRecurringLineTakesItsRateFromTheCompanyPolicyNotTheRequest() throws IOException {
        String s = read("RecurringScheduleService.java");
        assertTrue(s.contains("BigDecimal vatRate = lineVatRate(tenantId, req);"));
        assertTrue(s.contains("return vatPolicy.rateFor(tenantId, req);"));
        assertFalse(s.contains("BigDecimal vatRate = req.vatRate() != null ? req.vatRate() : vatRateProvider.ratePercent();"),
                "the request's own rate must not be taken as it is");
    }

    @Test void aVariableHoursContractTakesItsHourlyRateFromThePolicyToo() throws IOException {
        String s = read("RecurringScheduleService.java");
        assertEquals(1, count(s, "                hoursVatRate(tenantId, req),\n"));
        assertFalse(s.contains("req.hoursVatRate() != null ? req.hoursVatRate() : vatRateProvider.ratePercent(),\n                req.contractStartDate()"));
        assertTrue(s.contains("req.ratePerHour(), req.hoursVatRate()))"), "the contract's own rate is what the policy checks");
    }

    @Test void theConstructorIsUnchangedSoHandBuiltServicesStillWork() throws IOException {
        for (String f : new String[]{"RecurringScheduleService.java", "InvoiceService.java", "InvoicingScheduler.java"}) {
            String s = read(f);
            assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)"), f);
        }
        assertTrue(read("RecurringScheduleService.java").contains("if (vatPolicy == null) return req.vatRate() != null ? req.vatRate() : vatRateProvider.ratePercent();"));
    }

    @Test void everyDueDateComesFromTheCompanysBusinessDay() throws IOException {
        for (String f : new String[]{"InvoiceService.java", "RecurringScheduleService.java", "InvoicingScheduler.java"}) {
            String s = read(f);
            assertFalse(s.contains("resolveDueDate(tenantId, LocalDate.now())"), f + " uses the server's day");
            assertTrue(s.contains("BusinessCalendar.todayOf(calendar, tenantId)"), f);
        }
        assertEquals(2, count(read("InvoiceService.java"), "resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId))"), "issueInvoice and the auto-issue on payment");
        assertEquals(1, count(read("RecurringScheduleService.java"), "resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId))"));
        assertEquals(1, count(read("InvoicingScheduler.java"), "resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId))"));
    }
}
