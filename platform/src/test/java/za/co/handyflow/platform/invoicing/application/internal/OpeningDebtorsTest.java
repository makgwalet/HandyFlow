package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsRules.Checked;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsRules.Row;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OpeningDebtorsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private static Row row(String c, String n, String d, String due, String a) { return new Row(2, c, n, d, due, a); }

    private static Checked one(Row r, Set<String> existing) { return OpeningDebtorsRules.check(List.of(r), TODAY, existing).get(0); }

    @Test void validRow() {
        Checked c = one(row("Acme", "INV-0001", "2026-03-31", "2026-04-30", "1 234.50"), Set.of());
        assertNull(c.problem());
        assertEquals(new BigDecimal("1234.50"), c.amount());
        assertEquals(LocalDate.of(2026, 4, 30), c.dueDate());
    }

    @Test void dueDateDefaultsToInvoiceDate() {
        Checked c = one(row("Acme", "A1", "31/03/2026", "", "100"), Set.of());
        assertNull(c.problem());
        assertEquals(LocalDate.of(2026, 3, 31), c.dueDate());
    }

    @Test void amountFormats() {
        assertEquals(new BigDecimal("1234.50"), OpeningDebtorsRules.parseAmount("R1,234.50"));
        assertEquals(new BigDecimal("1234.50"), OpeningDebtorsRules.parseAmount("1234,50"));
        assertEquals(new BigDecimal("1234.00"), OpeningDebtorsRules.parseAmount("1,234"));
        assertNull(OpeningDebtorsRules.parseAmount("abc"));
        assertNull(OpeningDebtorsRules.parseAmount("10.123"));
    }

    @Test void badDatesAndAmounts() {
        assertNotNull(one(row("A", "N1", "2026-13-01", "", "10"), Set.of()).problem());
        assertNotNull(one(row("A", "N1", "2026-12-25", "", "10"), Set.of()).problem());
        assertNotNull(one(row("A", "N1", "2026-03-01", "2026-02-01", "10"), Set.of()).problem());
        assertNotNull(one(row("A", "N1", "2026-03-01", "", "0"), Set.of()).problem());
        assertNotNull(one(row("A", "N1", "2026-03-01", "", ""), Set.of()).problem());
    }

    @Test void duplicateNumbers() {
        List<Checked> out = OpeningDebtorsRules.check(List.of(
                row("A", "inv-1", "2026-03-01", "", "10"), row("B", "INV-1", "2026-03-01", "", "10")), TODAY, Set.of());
        assertNull(out.get(0).problem());
        assertTrue(out.get(1).problem().contains("more than once"));
        assertTrue(one(row("A", "inv-9", "2026-03-01", "", "10"), Set.of("INV-9")).problem().contains("already exists"));
    }

    @Test void missingFields() {
        assertNotNull(one(row("", "N", "2026-03-01", "", "10"), Set.of()).problem());
        assertNotNull(one(row("A", "", "2026-03-01", "", "10"), Set.of()).problem());
    }

    @Test void listLimits() {
        assertNotNull(OpeningDebtorsRules.listProblem(List.of()));
        assertNull(OpeningDebtorsRules.listProblem(List.of(row("A", "N", "2026-03-01", "", "10"))));
    }

    @Test void totalsAndProblemCount() {
        List<Checked> out = OpeningDebtorsRules.check(List.of(
                row("A", "N1", "2026-03-01", "", "10"), row("A", "N2", "2026-03-01", "", "x")), TODAY, Set.of());
        assertEquals(1L, OpeningDebtorsRules.problems(out));
        assertEquals(new BigDecimal("10.00"), OpeningDebtorsRules.total(out));
    }

    @Test void serviceNeverPublishesLedgerEventAndUsesNoVat() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/OpeningDebtorsService.java"));
        assertFalse(s.contains("publishEvent"));
        assertTrue(s.contains("BigDecimal.ZERO, 0));"));
        assertTrue(s.contains("issued_at"));
        assertTrue(s.contains("pg_advisory_xact_lock"));
    }
}
