package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.invoicing.PlatformInvoiceModel.Charge;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class PlatformInvoiceModelTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static PlatformInvoiceModel model() {
        return PlatformInvoiceModel.build("HF-INV-2026-0007", "Mokoena Plumbing", "accounts@mokoena.co.za", "4123456789", "November 2026",
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1),
                List.of(new Charge("Invoicing", false, d("499.00"), d("0.00"), d("0.00"), null), new Charge("HR & Payroll", false, d("1000.00"), d("10.00"), d("100.00"), "VOLUME:5 modules"),
                        new Charge("Fuel", true, d("0"), d("0"), d("0"), null)),
                d("1398.00"), d("209.70"), d("15.00"), d("1607.70"));
    }

    @Test void aTrialModuleIsListedAtNoCharge() {
        var m = model();
        assertFalse(m.lines().get(0).trial());
        assertTrue(m.lines().get(0).price().endsWith("499.00"));
        assertEquals("FREE (Trial)", m.lines().get(2).price());
        assertTrue(m.lines().get(2).trial());
    }

    @Test void aDiscountIsNamedAndTakenOff() {
        var l = model().lines();
        assertFalse(l.get(0).hasDiscount());
        assertTrue(l.get(1).price().endsWith("900.00"));
        assertTrue(l.get(1).discount().startsWith("Volume discount for 5 modules, 10%: -"));
        assertEquals("Discount code WELCOME, 12.5%: -" + za.co.handyflow.platform.shared.document.DocumentFormat.money(d("5")), PlatformInvoiceModel.discountText(d("12.50"), d("5"), "CODE:WELCOME"));
    }

    @Test void totalsAndVatLabelComeFromTheRateGiven() {
        var m = model();
        assertEquals("VAT (15%)", m.totalRows().get(1).label());
        assertEquals("Subtotal (excl. VAT)", m.totalRows().get(0).label());
        assertTrue(m.totalText().endsWith("1 607.70") || m.totalText().contains("607.70"));
        assertEquals("VAT (14.5%)", PlatformInvoiceModel.build("X", "T", null, null, "P", LocalDate.now(), LocalDate.now(), List.of(), d("0"), d("0"), d("14.50"), d("0")).totalRows().get(1).label());
    }

    @Test void theInvoiceNumberIsTheBankReference() {
        var m = model();
        assertEquals("Reference", m.bankRows().get(m.bankRows().size() - 1).label());
        assertEquals("HF-INV-2026-0007", m.bankRows().get(m.bankRows().size() - 1).value());
        assertEquals("TAX INVOICE", m.heading());
        assertEquals("Period: November 2026", m.periodText());
    }

    @Test void aMissingEmailIsLeftOut() {
        assertTrue(model().hasCustomerEmail());
        assertFalse(PlatformInvoiceModel.build("X", "T", " ", " ", "P", LocalDate.now(), LocalDate.now(), List.of(), d("0"), d("0"), d("15"), d("0")).hasCustomerEmail());
        assertTrue(model().hasCustomerVat());
    }

    @Test void theTemplateOnlyCallsWhatTheModelOffers() throws IOException {
        String html = Files.readString(Path.of("src/main/resources/documents/platform-invoice.html"));
        Matcher doc = Pattern.compile("\\bdoc\\.(\\w+)\\(\\)").matcher(html);
        while (doc.find()) {
            String n = doc.group(1);
            assertTrue(Arrays.stream(PlatformInvoiceModel.class.getMethods()).anyMatch(m -> m.getName().equals(n) && m.getParameterCount() == 0), "doc." + n + "()");
        }
        Matcher line = Pattern.compile("\\bl\\.(\\w+)\\(\\)").matcher(html);
        while (line.find()) {
            String n = line.group(1);
            // "l" is the module line in the table and a plain string in the seller loop; only the table uses accessors
            assertTrue(Arrays.stream(PlatformInvoiceModel.Line.class.getMethods()).anyMatch(m -> m.getName().equals(n) && m.getParameterCount() == 0), "l." + n + "()");
        }
        assertFalse(html.contains("th:utext=\"${doc"));
        assertTrue(html.contains("fragments :: styles") && html.contains("brand.css()"));
    }

    @Test void theInvoiceIsDrawnByTheDocumentEngine() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/billing/invoicing/SubscriptionInvoices.java"));
        assertFalse(s.contains("itextpdf"));
        assertTrue(s.contains("renderer.pdf(\"platform-invoice\""));
        assertTrue(s.contains("inv.get(\"vat_rate\")"), "the VAT label is the rate stored on the invoice, not the rate of today");
    }
}
