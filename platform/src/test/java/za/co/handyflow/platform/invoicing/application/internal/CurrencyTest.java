package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CurrencyTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void rateAndCodeChecks() {
        assertNull(CurrencyRules.problem(null, null));
        assertNull(CurrencyRules.problem("ZAR", null));
        assertNull(CurrencyRules.problem("usd", d("18.5")));
        assertNotNull(CurrencyRules.problem("USD", null));
        assertNotNull(CurrencyRules.problem("USD", d("0")));
        assertNotNull(CurrencyRules.problem("XYZ", d("1")));
        assertNotNull(CurrencyRules.problem("USD", d("1.1234567")));
        assertNotNull(CurrencyRules.problem("USD", d("99999999")));
    }

    @Test void conversions() {
        assertEquals(d("1850.00"), CurrencyRules.toBase(d("100.00"), d("18.5")));
        assertEquals(d("5.41"), CurrencyRules.fromBase(d("100.00"), d("18.5")));
        assertEquals(d("1850.00"), CurrencyRules.baseLine(d("2"), d("50.00"), d("0"), d("18.5")));
    }

    @Test void foreignLineAndVat() {
        assertEquals(d("90.00"), CurrencyRules.foreignLine(d("2"), d("50.00"), d("10")));
        assertEquals(d("13.50"), CurrencyRules.foreignVat(d("90.00"), d("15")));
        assertEquals(d("0.00"), CurrencyRules.foreignVat(d("90.00"), d("0")));
    }

    @Test void noteStatesRateAndRandEquivalent() {
        String n = CurrencyRules.note("usd", d("18.500000"), d("2127.50"), d("277.50"));
        assertTrue(n.contains("USD"));
        assertTrue(n.contains("R18.5 per USD"));
        assertTrue(n.contains("R2127.50"));
        assertTrue(n.contains("VAT R277.50"));
    }

    @Test void wiring() throws Exception {
        String root = "src/main/java/za/co/handyflow/platform/";
        String compose = Files.readString(Path.of(root + "invoicing/application/internal/InvoiceComposeService.java"));
        assertTrue(compose.contains("CurrencyRules.problem"));
        assertTrue(compose.contains("createForeign"));
        assertTrue(compose.contains("currencyService.stamp"));
        String quote = Files.readString(Path.of(root + "invoicing/application/internal/QuoteComposeService.java"));
        assertTrue(quote.contains("CurrencyRules.problem"));
        assertTrue(quote.contains("currencyService.stamp"));
        String pdf = Files.readString(Path.of(root + "invoicing/application/internal/InvoicePdfService.java"));
        assertTrue(pdf.contains("DocumentFormat.inCurrency"));
        String qpdf = Files.readString(Path.of(root + "invoicing/application/internal/QuotePdfService.java"));
        assertTrue(qpdf.contains("inCurrency"));
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1008__foreign_currency.sql"));
        assertTrue(mig.contains("foreign_unit_price"));
        assertTrue(mig.contains("inv_currency_rate"));
        String ctl = Files.readString(Path.of(root + "invoicing/api/DocumentExtrasController.java"));
        assertTrue(ctl.contains("/currencies"));
        assertTrue(ctl.contains("/{kind}/{id}/currency"));
    }

    @Test void supportedListHasRandNeighbours() {
        assertTrue(CurrencyRules.SUPPORTED.containsAll(List.of("USD", "EUR", "GBP", "BWP", "NAD")));
        assertFalse(CurrencyRules.SUPPORTED.contains("ZAR"));
    }
}
