package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: receipts, statements, quote conversion and VAT settings use the company's business day, not the server's. */
class BusinessDayWiringTest {

    private static final String DIR = "src/main/java/za/co/handyflow/platform/invoicing/application/internal/";
    private static String read(String file) throws IOException { return Files.readString(Path.of(DIR + file)); }

    @Test void receiptsAreDatedAndCheckedAgainstTheCompanysToday() throws IOException {
        String s = read("ReceiptService.java");
        assertFalse(s.contains("LocalDate.now()"), "no server-clock date left");
        assertFalse(s.contains("ZoneId.systemDefault()"), "no server zone left");
        assertTrue(s.contains("private LocalDate receivedOn(TenantId tenantId, LocalDate d)"));
        assertTrue(s.contains("if (on.isAfter(today)) throw bad(\"The date received cannot be in the future\""));
        assertTrue(s.contains("BusinessCalendar.zoneOf(calendar, tenantId)"));
    }

    @Test void statementsAgeInvoicesFromTheCompanysTodayAndZone() throws IOException {
        String s = read("StatementOfAccountService.java");
        assertTrue(s.contains("LocalDate today = today(tenantId);"));
        assertFalse(s.contains("SAST"));
        assertEquals(3, s.split("BusinessCalendar.zoneOf\\(calendar, tenantId\\)", -1).length - 1);
    }

    @Test void convertingAQuoteDuesTheInvoiceFromTheCompanysToday() throws IOException {
        String s = read("QuoteService.java");
        assertTrue(s.contains("paymentTermsResolver.resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId))"));
        assertFalse(s.contains("LocalDate.now()"));
    }

    @Test void vatSettingsAreCheckedAgainstTheCompanysToday() throws IOException {
        String s = read("VatSettingService.java");
        assertFalse(s.contains("LocalDate.now("));
        assertFalse(s.contains("today()"));
        assertTrue(s.contains("on == null ? today(tenantId) : on"));
        assertTrue(s.contains("VatRules.checkCancel(v.getEffectiveFrom(), today(tenantId))"));
    }

    @Test void theRecurringDelayListUsesTheCompanysToday() throws IOException {
        String s = read("RecurringScheduleService.java");
        assertTrue(s.contains("delayQueue.list(tenantId, today(tenantId), maxDelayDays)"));
    }

    @Test void theCalendarIsFieldInjectedSoHandBuiltServicesStillConstruct() throws IOException {
        for (String f : new String[]{"ReceiptService.java", "QuoteService.java", "StatementOfAccountService.java", "VatSettingService.java"}) {
            String s = read(f);
            assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.BusinessCalendar calendar;"), f);
        }
    }
}
