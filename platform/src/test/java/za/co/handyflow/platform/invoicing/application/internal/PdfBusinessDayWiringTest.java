package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** PDF dates come from the company's own calendar, not the server clock or the server's time zone. */
class PdfBusinessDayWiringTest {

    private static final String DIR = "src/main/java/za/co/handyflow/platform/invoicing/application/internal/";
    private static final String[] FILES = {"InvoicePdfService.java", "QuotePdfService.java", "StatementOfAccountPdfService.java"};

    @Test void noPdfServiceReadsTheServerClockOrZone() throws IOException {
        for (String f : FILES) {
            String s = Files.readString(Path.of(DIR + f));
            assertFalse(s.contains("LocalDate.now()"), f + " must use the company's day");
            assertFalse(s.contains("ZoneId.systemDefault()"), f + " must use the company's zone");
            assertTrue(s.contains("BusinessCalendar.todayOf(calendar, tenantId)"), f);
        }
    }

    @Test void invoiceAndQuoteConvertTimestampsInTheCompanyZone() throws IOException {
        for (String f : new String[]{"InvoicePdfService.java", "QuotePdfService.java"}) {
            String s = Files.readString(Path.of(DIR + f));
            assertTrue(s.contains(".atZone(zone(tenantId))"), f);
            assertTrue(s.contains("addHeader(doc,") && s.contains("tenant, tenantId, regular, bold);"), f);
        }
    }

    @Test void theCalendarIsFieldInjectedSoHandBuiltServicesKeepTheirConstructors() throws IOException {
        for (String f : FILES) {
            String s = Files.readString(Path.of(DIR + f));
            assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.BusinessCalendar calendar;"), f);
        }
    }

    @Test void statementGeneratedDateUsesTheCompanyDay() throws IOException {
        String s = Files.readString(Path.of(DIR + "StatementOfAccountPdfService.java"));
        assertTrue(s.contains("\"Generated: \" + today(tenantId).format(DATE_FMT)"));
    }

    @Test void creditNoteAndReceiptPdfsConvertTimestampsInTheCompanyZone() throws IOException {
        for (String f : new String[]{"CreditNotePdfService.java", "ReceiptPdfService.java"}) {
            String s = Files.readString(Path.of(DIR + f));
            assertFalse(s.contains("ZoneId.systemDefault()"), f);
            assertTrue(s.contains(".atZone(zone(tenantId))"), f);
            assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.shared.BusinessCalendar calendar;"), f);
        }
        assertTrue(Files.readString(Path.of(DIR + "ReceiptPdfService.java")).contains("addReceiptDetails(document, invoice, tenantId, amountPaid, paidAt,"));
    }

    @Test void supplierStatementAndNewRecurringBillTemplatesUseTheCompanyDay() throws IOException {
        String pdf = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/ap/application/internal/ApPdfGenerator.java"));
        assertFalse(pdf.contains("LocalDate.now("));
        assertTrue(pdf.contains("DATE_FMT.format(today(tenantId))"));
        String tpl = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/ap/domain/model/ApRecurringBillTemplate.java"));
        assertTrue(tpl.contains("computeInitialDueDate(today != null ? today : LocalDate.now(), dayOfMonth)"));
        String svc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/ap/application/internal/ApRecurringBillService.java"));
        assertTrue(svc.contains("req.notes(), createdBy, today(tenantId));"));
    }
}
