package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InvoicingReportWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void bothReportsAreReadOnlyAndForTheCallersCompany() throws Exception {
        for (String f : new String[]{"application/internal/DebtorsService.java", "application/internal/SalesReportService.java"}) {
            String s = read(f);
            assertTrue(s.contains("@Transactional(readOnly = true)"), f);
            assertFalse(s.contains("INSERT") || s.contains("UPDATE ") || s.contains("DELETE"), f);
            assertTrue(s.contains("tenantId.getValue()"), f);
        }
    }

    @Test void reportsNeedInvoiceRead() throws Exception {
        String c = read("api/InvoicingReportController.java");
        for (String path : new String[]{"@GetMapping(\"/debtors\")", "@GetMapping(\"/sales\")"}) {
            int a = c.indexOf(path);
            assertTrue(a > 0, path);
            assertTrue(c.substring(a, a + 120).contains("hasAuthority('INVOICE_READ')"), path);
        }
        assertTrue(c.contains("/api/v1/invoicing/reports"));
    }

    @Test void theSalesPeriodIsCheckedBeforeAnyQuery() throws Exception {
        String s = read("application/internal/SalesReportService.java");
        assertTrue(s.indexOf("SalesReportRules.problem") > 0 && s.indexOf("SalesReportRules.problem") < s.indexOf("jdbc.query"));
    }

    @Test void theCompanysDayDecidesTheDefaultPeriodAndTheAgeing() throws Exception {
        assertTrue(read("application/internal/SalesReportService.java").contains("BusinessCalendar.todayOf(calendar, tenantId)"));
        assertTrue(read("application/internal/DebtorsService.java").contains("BusinessCalendar.todayOf(calendar, tenantId)"));
    }
}
