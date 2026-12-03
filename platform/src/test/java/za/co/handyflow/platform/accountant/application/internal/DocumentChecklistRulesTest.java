package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.DocumentChecklistRules.Item;
import za.co.handyflow.platform.accountant.application.internal.DocumentChecklistRules.Row;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DocumentChecklistRulesTest {
    private static final List<String> TYPES = List.of("PTY_LTD", "CC", "SOLE_PROP", "TRUST", "NPO", "INDIVIDUAL", "PARTNERSHIP", "FOREIGN", "ARTIST", "TRADER", "OTHER");

    @Test void everyKindOfClientGetsAChecklistWithUniqueKeys() {
        for (String type : TYPES) {
            List<Item> items = DocumentChecklistRules.checklistFor(type, true);
            assertTrue(items.size() >= 6, type);
            assertEquals(items.size(), items.stream().map(Item::key).distinct().count(), type + " has a repeated key");
        }
        assertFalse(DocumentChecklistRules.checklistFor(null, false).isEmpty());
    }

    @Test void theVatLineIsOnlyForVatRegisteredClients() {
        assertTrue(DocumentChecklistRules.checklistFor("PTY_LTD", true).stream().anyMatch(i -> i.key().equals("VAT_RETURNS")));
        assertFalse(DocumentChecklistRules.checklistFor("PTY_LTD", false).stream().anyMatch(i -> i.key().equals("VAT_RETURNS")));
    }

    @Test void peopleAndTrustsAskForTheirOwnDocuments() {
        Set<String> person = Set.copyOf(DocumentChecklistRules.checklistFor("INDIVIDUAL", false).stream().map(Item::key).toList());
        assertTrue(person.contains("IRP5") && person.contains("MEDICAL_AID") && !person.contains("PAYROLL"));
        Set<String> trust = Set.copyOf(DocumentChecklistRules.checklistFor("TRUST", false).stream().map(Item::key).toList());
        assertTrue(trust.contains("TRUST_DEED") && trust.contains("DISTRIBUTIONS"));
    }

    @Test void everyLabelMatchesItsOwnItemSoARequestWeMakeIsRecognisedLater() {
        for (String type : TYPES)
            for (Item item : DocumentChecklistRules.checklistFor(type, true))
                assertEquals(item.key(), DocumentChecklistRules.classify(item.label(), DocumentChecklistRules.checklistFor(type, true)), type + ": " + item.label());
    }

    @Test void fileNamesAreMatchedIgnoringCaseSeparatorsAndExtensions() {
        List<Item> items = DocumentChecklistRules.checklistFor("PTY_LTD", true);
        assertEquals("BANK_STATEMENTS", DocumentChecklistRules.classify("FNB_Bank-Statement_Jan.PDF", items));
        assertEquals("VAT_RETURNS", DocumentChecklistRules.classify("VAT201 Oct.pdf", items));
        assertEquals("PAYROLL", DocumentChecklistRules.classify("EMP201_march.pdf", items));
        assertNull(DocumentChecklistRules.classify("IMG_2231.jpg", items));
        assertNull(DocumentChecklistRules.classify(null, items));
    }

    @Test void theLongestKeywordWins() {
        List<Item> items = DocumentChecklistRules.checklistFor("PTY_LTD", true);
        assertEquals("PRIOR_YEAR", DocumentChecklistRules.classify("2025 financial statements.pdf", items));
        assertEquals("LOANS", DocumentChecklistRules.classify("Loan agreement signed.pdf", items));
    }

    @Test void coverageSeparatesReceivedRequestedAndMissing() {
        List<Item> items = DocumentChecklistRules.checklistFor("PTY_LTD", true);
        List<Row> rows = DocumentChecklistRules.coverage(items, List.of("bank statements 2026.pdf"),
                List.of("Supplier invoices and receipts for expenses"), List.of("VAT returns submitted for the year and the workings"));
        assertEquals(DocumentChecklistRules.RECEIVED, status(rows, "BANK_STATEMENTS"));
        assertEquals(DocumentChecklistRules.REQUESTED, status(rows, "SUPPLIER_INVOICES"));
        assertEquals(DocumentChecklistRules.RECEIVED, status(rows, "VAT_RETURNS"));
        assertEquals(DocumentChecklistRules.MISSING, status(rows, "PAYROLL"));
        assertEquals(items.size(), rows.size());
    }

    @Test void aFileBeatsAnOpenRequest() {
        List<Item> items = DocumentChecklistRules.checklistFor("PTY_LTD", false);
        List<Row> rows = DocumentChecklistRules.coverage(items, List.of("bank statement.pdf"), List.of("Bank statements for every account for the year"), List.of());
        assertEquals(DocumentChecklistRules.RECEIVED, status(rows, "BANK_STATEMENTS"));
    }

    @Test void theDefaultYearIsTheLatestOneThatHasEnded() {
        assertEquals(2025, DocumentChecklistRules.defaultYear(2, LocalDate.of(2026, 1, 15)));   // FY2026 ends 28 Feb 2026, not over yet
        assertEquals(2026, DocumentChecklistRules.defaultYear(2, LocalDate.of(2026, 3, 15)));
        assertEquals(2025, DocumentChecklistRules.defaultYear(12, LocalDate.of(2026, 6, 1)));   // December year end
        assertEquals(2026, DocumentChecklistRules.defaultYear(12, LocalDate.of(2027, 1, 5)));
    }

    private static String status(List<Row> rows, String key) { return rows.stream().filter(r -> r.key().equals(key)).findFirst().orElseThrow().status(); }
}
