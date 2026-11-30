package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InvoicingSettingsTest {
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel)); }

    // --- default notes ---
    @Test void blankNotesRemoveTheDefault() {
        assertNull(DocumentDefaultsRules.clean(null));
        assertNull(DocumentDefaultsRules.clean("  \r\n "));
        assertEquals("Thank you.\nPay by EFT.", DocumentDefaultsRules.clean("  Thank you.\r\nPay by EFT. \r"));
    }

    @Test void notesHaveALimit() {
        assertNull(DocumentDefaultsRules.problem("The invoice notes", "x".repeat(2000)));
        assertTrue(DocumentDefaultsRules.problem("The invoice notes", "x".repeat(2001)).startsWith("The invoice notes can be at most 2000"));
        assertNull(DocumentDefaultsRules.problem("n", null));
    }

    // --- numbering ---
    @Test void theNumberIsWrittenLikeTheEngineWritesIt() {
        assertEquals("FPS-INV-00042", NumberingRules.format("FPS", "INV", null, 5, false, 2026, 42));
        assertEquals("FPS-INV-2026-000042", NumberingRules.format("FPS", "INV", null, 6, true, 2026, 42));
        assertEquals("ACME-00007", NumberingRules.format("FPS", "INV", "ACME", 5, false, 2026, 7));
    }

    @Test void theFormatMatchesTheEnginesSource() throws Exception {
        String e = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/identity/application/internal/TenantNumberingEngine.java"));
        assertTrue(e.contains("tenantCode + \"-\" + typeCode") && e.contains("prefix + \"-\" + Year.now().getValue() + \"-\" + seqPart") && e.contains("int padding = (config != null) ? config.getPadding() : 5;"));
        assertEquals(5, NumberingRules.DEFAULT_PADDING);
        assertFalse(NumberingRules.DEFAULT_INCLUDE_YEAR);
    }

    @Test void theSeriesUseTheSequenceNamesAndDefaultsOfTheGenerators() throws Exception {
        assertTrue(read("application/internal/InvoiceNumberGenerator.java").contains("SEQUENCE_NAME = \"INVOICE\"") && read("application/internal/InvoiceNumberGenerator.java").contains("\"INV\""));
        assertTrue(read("application/internal/QuoteNumberGenerator.java").contains("SEQUENCE_NAME = \"QUOTE\"") && read("application/internal/QuoteNumberGenerator.java").contains("\"QT\""));
        assertTrue(read("application/internal/CreditNoteNumberGenerator.java").contains("SEQUENCE_NAME = \"CREDIT_NOTE\"") && read("application/internal/CreditNoteNumberGenerator.java").contains("\"CN\""));
        assertEquals(3, NumberingRules.SERIES.size());
        assertEquals("QT", NumberingRules.series("QUOTE").get().defaultTypeCode());
        assertTrue(NumberingRules.series("RECEIPT").isEmpty());
    }

    @Test void codesAreShortCapitals() {
        assertEquals("INV", NumberingRules.cleanTypeCode(" inv "));
        assertNull(NumberingRules.typeCodeProblem("A1"));
        assertNotNull(NumberingRules.typeCodeProblem("TOOLONGX"));
        assertNotNull(NumberingRules.typeCodeProblem("IN-V"));
        assertNotNull(NumberingRules.typeCodeProblem(""));
        assertNotNull(NumberingRules.typeCodeProblem(null));
    }

    @Test void digitsAreBounded() {
        assertNull(NumberingRules.paddingProblem(3));
        assertNull(NumberingRules.paddingProblem(10));
        assertNotNull(NumberingRules.paddingProblem(2));
        assertNotNull(NumberingRules.paddingProblem(11));
    }

    @Test void theNextNumberCanOnlyGoUp() {
        assertNull(NumberingRules.nextProblem(41, 42, 5), "exactly the next one is fine");
        assertNull(NumberingRules.nextProblem(41, 1000, 5));
        assertNotNull(NumberingRules.nextProblem(41, 41, 5), "41 was already used");
        assertNotNull(NumberingRules.nextProblem(41, 10, 5));
        assertNotNull(NumberingRules.nextProblem(0, 0, 5));
        assertNotNull(NumberingRules.nextProblem(0, 100000, 5), "six digits do not fit five");
        assertNull(NumberingRules.nextProblem(0, 100000, 6));
    }

    // --- wiring ---
    @Test void savingNumberingNeverLowersTheCounterAndKeepsThePrefixOverride() throws Exception {
        String s = read("application/internal/NumberingSettingsService.java");
        assertTrue(s.contains("WHERE tenant_number_sequences.last_value < EXCLUDED.last_value"));
        assertFalse(s.contains("prefix_override = EXCLUDED"));
        assertTrue(s.indexOf("NumberingRules.nextProblem") < s.indexOf("INSERT INTO tenant_numbering_config"), "checked before anything is written");
        assertTrue(s.contains("tenant_id = ?") && s.contains("tenantId.getValue()"));
        assertTrue(s.contains("include_year = EXCLUDED.include_year"), "explicit values: the table defaults differ from the engine's");
    }

    @Test void readingNeedsInvoiceReadAndChangingNeedsSettingsManage() throws Exception {
        String c = read("api/InvoicingSettingsController.java");
        for (String get : new String[]{"@GetMapping(\"/documents\")", "@GetMapping(\"/numbering\")"}) {
            int a = c.indexOf(get); assertTrue(a > 0, get);
            assertTrue(c.substring(a, a + 120).contains("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')"), get);
        }
        for (String put : new String[]{"@PutMapping(\"/documents\")", "@PutMapping(\"/numbering/{documentType}\")"}) {
            int a = c.indexOf(put); assertTrue(a > 0, put);
            assertTrue(c.substring(a, a + 120).contains("hasAuthority('SETTINGS_MANAGE')"), put);
        }
    }

    @Test void theMigrationIsKeyedByTenant() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V994__invoice_document_defaults.sql"));
        assertTrue(m.contains("tenant_id     UUID         NOT NULL PRIMARY KEY") && m.contains("invoice_notes") && m.contains("quote_notes"));
    }
}
