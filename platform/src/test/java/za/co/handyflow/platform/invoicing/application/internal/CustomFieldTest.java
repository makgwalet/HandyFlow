package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.CustomFieldRules.Def;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CustomFieldTest {

    private static final UUID F1 = UUID.randomUUID(), F2 = UUID.randomUUID(), F3 = UUID.randomUUID();
    private static final List<Def> DEFS = List.of(
            new Def(F1, "Cost centre", "TEXT", true, true, true),
            new Def(F2, "Hours", "NUMBER", false, false, true),
            new Def(F3, "Old", "TEXT", true, true, false));

    @Test void definitions() {
        assertNull(CustomFieldRules.defProblem("INVOICE", "TEXT", "PO"));
        assertNotNull(CustomFieldRules.defProblem("BOOKING", "TEXT", "PO"));
        assertNotNull(CustomFieldRules.defProblem("QUOTE", "FILE", "PO"));
        assertNotNull(CustomFieldRules.defProblem("QUOTE", "TEXT", " "));
        assertNotNull(CustomFieldRules.labelProblem("x".repeat(61)));
    }

    @Test void valuesFitTheirType() {
        assertNull(CustomFieldRules.valueProblem("NUMBER", "Hours", "12.5"));
        assertNull(CustomFieldRules.valueProblem("NUMBER", "Hours", ""));
        assertNotNull(CustomFieldRules.valueProblem("NUMBER", "Hours", "12,5"));
        assertNotNull(CustomFieldRules.valueProblem("NUMBER", "Hours", "abc"));
        assertNull(CustomFieldRules.valueProblem("DATE", "When", "2026-03-31"));
        assertNotNull(CustomFieldRules.valueProblem("DATE", "When", "2026-13-01"));
        assertNotNull(CustomFieldRules.valueProblem("DATE", "When", "31/03/2026"));
        assertNotNull(CustomFieldRules.valueProblem("TEXT", "Note", "x".repeat(201)));
    }

    @Test void requiredAndUnknownFields() {
        assertNull(CustomFieldRules.check(DEFS, Map.of(F1, "4410")));
        assertTrue(CustomFieldRules.check(DEFS, Map.of(F2, "3")).contains("Cost centre is required"));
        assertTrue(CustomFieldRules.check(DEFS, Map.of(F1, "4410", UUID.randomUUID(), "x")).contains("no longer exists"));
        assertTrue(CustomFieldRules.check(DEFS, Map.of(F1, "4410", F3, "x")).contains("no longer exists"));
        assertNotNull(CustomFieldRules.check(DEFS, Map.of(F1, "4410", F2, "many")));
    }

    @Test void printing() {
        assertEquals(List.of("Cost centre: 4410"), CustomFieldRules.printLines(DEFS, Map.of(F1, " 4410 ", F2, "3")));
        assertEquals(List.of(), CustomFieldRules.printLines(DEFS, Map.of(F2, "3")));
        assertEquals("Pay in 30 days\n\nCost centre: 4410", CustomFieldRules.withPrinted("Pay in 30 days", List.of("Cost centre: 4410")));
        assertEquals("Cost centre: 4410", CustomFieldRules.withPrinted(null, List.of("Cost centre: 4410")));
        assertEquals("Pay", CustomFieldRules.withPrinted("Pay", List.of()));
    }

    @Test void attachments() {
        assertNull(AttachmentRules.problem("order.pdf", 1000, 0));
        assertNotNull(AttachmentRules.problem("order.exe", 1000, 0));
        assertNotNull(AttachmentRules.problem("order.pdf", 0, 0));
        assertNotNull(AttachmentRules.problem("order.pdf", AttachmentRules.MAX_BYTES + 1, 0));
        assertNotNull(AttachmentRules.problem("order.pdf", 10, AttachmentRules.MAX_PER_DOCUMENT));
        assertNotNull(AttachmentRules.problem("", 10, 0));
        assertEquals("a.pdf", AttachmentRules.cleanName("C:\\Users\\me\\a.pdf"));
        assertEquals("a.pdf", AttachmentRules.cleanName("../../a.pdf"));
        assertEquals("a_b.pdf", AttachmentRules.cleanName("a<b.pdf"));
        assertEquals("pdf", AttachmentRules.extension("A.PDF"));
    }

    @Test void wiring() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/invoicing/";
        assertTrue(Files.readString(Path.of(base + "application/internal/InvoicePdfService.java")).contains("CustomFieldRules.withPrinted"));
        assertTrue(Files.readString(Path.of(base + "application/internal/QuotePdfService.java")).contains("CustomFieldRules.withPrinted"));
        String c = Files.readString(Path.of(base + "api/DocumentExtrasController.java"));
        assertTrue(c.contains("nosniff"));
        assertTrue(c.contains("multipart/form-data"));
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V1007__custom_fields_attachments.sql")).contains("inv_attachment"));
    }
}
