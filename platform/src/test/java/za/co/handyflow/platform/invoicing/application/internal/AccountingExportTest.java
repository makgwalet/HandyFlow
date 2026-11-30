package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.AccountingExportRules.Options;
import za.co.handyflow.platform.invoicing.application.internal.AccountingExportRules.Row;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AccountingExportTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static Row row(String name, String desc, String vat) {
        return new Row("INV-1", name, "a@b.co", "PO 7", LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 5), desc, d("2.00"), d("150.00"), d("10"), d(vat));
    }

    @Test void requestChecks() {
        LocalDate a = LocalDate.of(2026, 1, 1);
        assertNull(AccountingExportRules.problem("XERO", a, a.plusDays(30)));
        assertNotNull(AccountingExportRules.problem("quickbooks", a, a.plusDays(30)));
        assertNotNull(AccountingExportRules.problem("xero", null, a));
        assertNotNull(AccountingExportRules.problem("xero", a, a.minusDays(1)));
        assertNotNull(AccountingExportRules.problem("xero", a, a.plusDays(400)));
    }

    @Test void xeroLayout() {
        String csv = AccountingExportRules.csv("xero", List.of(row("Acme, Ltd", "Gate repair", "15"), row("Acme, Ltd", "Zero item", "0")), null);
        String[] lines = csv.split("\r\n");
        assertEquals(3, lines.length);
        assertTrue(lines[0].startsWith("*ContactName,EmailAddress"));
        assertEquals(27, lines[0].split(",", -1).length);
        assertTrue(lines[1].startsWith("\"Acme, Ltd\",a@b.co"));
        assertTrue(lines[1].contains(",INV-1,PO 7,05/11/2026,05/12/2026,,Gate repair,2,150,10,200,15% (VAT on Income),"));
        assertTrue(lines[2].contains(",Zero Rated,"));
    }

    @Test void optionsOverrideDefaults() {
        String csv = AccountingExportRules.csv("xero", List.of(row("A", "x", "15")), new Options("400", "Standard 15%", " "));
        assertTrue(csv.contains(",400,Standard 15%,"));
        assertEquals("200", new Options(null, null, null).withDefaults().salesAccount());
    }

    @Test void sageAndGeneric() {
        String sage = AccountingExportRules.csv("sage", List.of(row("A", "x", "15")), null);
        assertTrue(sage.startsWith("Customer,Email,Invoice Number"));
        assertTrue(sage.contains("INV-1,05/11/2026,05/12/2026,PO 7,x,2,150,10,200,15% (VAT on Income)"));
        String gen = AccountingExportRules.csv("generic", List.of(row("A", "x", "15")), null);
        assertTrue(gen.contains("2026-11-05,2026-12-05,x,2,150,10,15,270"), gen);
    }

    @Test void spreadsheetFormulasAreDefused() {
        assertEquals("'=HYPERLINK(\"x\")".replace("\"", "\"\""), AccountingExportRules.cell("=HYPERLINK(\"x\")").replaceAll("^\"|\"$", ""));
        assertEquals("'@cmd", AccountingExportRules.cell("@cmd"));
        assertEquals("'+1", AccountingExportRules.cell("+1"));
        assertEquals("plain", AccountingExportRules.cell("plain"));
        assertEquals("\"a\"\"b\"", AccountingExportRules.cell("a\"b"));
        assertEquals("", AccountingExportRules.cell(null));
    }

    @Test void fileName() {
        assertEquals("invoices-xero-2026-11-01-to-2026-11-30.csv", AccountingExportRules.fileName("Xero", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
    }

    @Test void wiring() throws Exception {
        String svc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/AccountingExportService.java"));
        assertTrue(svc.contains("i.tenant_id = ?"));
        assertTrue(svc.contains("voided_at IS NULL"));
        assertTrue(svc.contains("allowedBranchIds"));
        String ctl = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/api/AccountingExportController.java"));
        assertTrue(ctl.contains("INVOICE_READ"));
        assertFalse(ctl.contains("@PostMapping"));
    }
}
