package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DiscountTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void lineTotalLessDiscount() {
        assertEquals(d("900.00"), DiscountRules.lineTotal(d("10"), d("100"), d("10")));
        assertEquals(d("1000.00"), DiscountRules.lineTotal(d("10"), d("100"), null));
        assertEquals(d("0.00"), DiscountRules.lineTotal(d("10"), d("100"), d("100")));
        assertEquals(d("33.33"), DiscountRules.lineTotal(d("1"), d("50"), d("33.34")));
    }

    @Test void amountTakenOff() {
        assertEquals(d("100.00"), DiscountRules.amount(d("10"), d("100"), d("10")));
        assertEquals(d("0.00"), DiscountRules.amount(d("10"), d("100"), null));
    }

    @Test void limitsAndLabel() {
        assertNull(DiscountRules.problem(null));
        assertNull(DiscountRules.problem(d("0")));
        assertNull(DiscountRules.problem(d("100")));
        assertNotNull(DiscountRules.problem(d("-1")));
        assertNotNull(DiscountRules.problem(d("100.01")));
        assertEquals("Discount 10%", DiscountRules.label(d("10.00")));
        assertEquals("Discount 12.5%", DiscountRules.label(d("12.50")));
        assertNull(DiscountRules.label(d("0")));
        assertNull(DiscountRules.label(null));
    }

    @Test void wiring() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/invoicing/";
        String ili = Files.readString(Path.of(base + "domain/model/InvoiceLineItem.java"));
        assertTrue(ili.contains("DiscountRules.lineTotal(quantity, unitPrice, discountPercent)"));
        assertTrue(Files.readString(Path.of(base + "domain/model/QuoteLineItem.java")).contains("DiscountRules.lineTotal"));
        assertTrue(Files.readString(Path.of(base + "application/internal/InvoiceComposeService.java")).contains("l.discountPercent()"));
        assertTrue(Files.readString(Path.of(base + "application/internal/QuoteComposeService.java")).contains("l.discountPercent()"));
        String conv = Files.readString(Path.of(base + "application/internal/QuoteService.java"));
        assertTrue(conv.contains("percent == null ? qli.getDiscountPercent()"));
        assertTrue(Files.readString(Path.of(base + "application/internal/InvoiceDocumentModel.java")).contains("DiscountRules.label"));
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V1005__line_discounts.sql")).contains("discount_percent"));
    }
}
