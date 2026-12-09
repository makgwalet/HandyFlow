package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyImportRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyImportRules.Line;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyImportRules.Result;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyImportRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static Line line(int row, String ref, String name, String amt) {
        return new Line(row, ref, name, amt == null ? null : new BigDecimal(amt), "a@b.co", null, null, null);
    }
    private static long errors(Result r) { return r.problems().stream().filter(p -> "ERROR".equals(p.severity())).count(); }

    @Test
    void aCleanBatchCanBePlaced() {
        Result r = CollAgencyImportRules.check(List.of(line(1, "A1", "Ann", "100.00"), line(2, "A2", "Bob", "250.50")), Set.of(), null, null, TODAY);
        assertTrue(r.canPlace());
        assertEquals(0, new BigDecimal("350.50").compareTo(r.total()));
        assertNull(r.countMatches());
    }

    @Test
    void missingNameAndBadAmountAreErrors() {
        Result r = CollAgencyImportRules.check(List.of(line(1, "A1", " ", "100"), line(2, "A2", "Bob", "0"), line(3, "A3", "Cy", null)), Set.of(), null, null, TODAY);
        assertEquals(3, errors(r));
        assertFalse(r.canPlace());
    }

    @Test
    void duplicateReferencesInTheFileAreCaughtIgnoringCase() {
        Result r = CollAgencyImportRules.check(List.of(line(1, "ab-1", "Ann", "10"), line(2, "AB-1 ", "Bob", "10")), Set.of(), null, null, TODAY);
        assertEquals(1, errors(r));
        assertTrue(r.problems().get(0).message().contains("row 1"));
    }

    @Test
    void referencesAlreadyPlacedForTheClientAreCaught() {
        Result r = CollAgencyImportRules.check(List.of(line(1, "AB-1", "Ann", "10")), Set.of("ab-1"), null, null, TODAY);
        assertEquals(1, errors(r));
        assertTrue(r.problems().get(0).message().contains("already placed"));
    }

    @Test
    void aBlankReferenceIsOnlyAWarning() {
        Result r = CollAgencyImportRules.check(List.of(line(1, "", "Ann", "10"), line(2, null, "Bob", "10")), Set.of(), null, null, TODAY);
        assertEquals(0, errors(r));
        assertTrue(r.canPlace());
        assertEquals(2, r.problems().size());
    }

    @Test
    void contactAndDateWarnings() {
        Line l = new Line(1, "A1", "Ann", BigDecimal.TEN, "not-an-email", null, null, TODAY.plusDays(1));
        Result r = CollAgencyImportRules.check(List.of(l), Set.of(), null, null, TODAY);
        assertEquals(2, r.problems().size()); // bad email, future date; the email counts as a contact detail
        Line none = new Line(2, "A2", "Bob", BigDecimal.TEN, null, " ", null, null);
        assertTrue(CollAgencyImportRules.check(List.of(none), Set.of(), null, null, TODAY).problems().get(0).message().contains("cannot be contacted"));
    }

    @Test
    void statedCountAndTotalMustMatch() {
        var lines = List.of(line(1, "A1", "Ann", "100.00"), line(2, "A2", "Bob", "50.00"));
        assertTrue(CollAgencyImportRules.check(lines, Set.of(), 2, new BigDecimal("150"), TODAY).canPlace());
        Result wrongCount = CollAgencyImportRules.check(lines, Set.of(), 3, null, TODAY);
        assertFalse(wrongCount.canPlace());
        assertEquals(Boolean.FALSE, wrongCount.countMatches());
        Result wrongTotal = CollAgencyImportRules.check(lines, Set.of(), null, new BigDecimal("149.99"), TODAY);
        assertFalse(wrongTotal.canPlace());
        assertNotNull(CollAgencyImportRules.reconciliationProblem(2, new BigDecimal("150.00"), 2, new BigDecimal("149.99")));
        assertNull(CollAgencyImportRules.reconciliationProblem(2, new BigDecimal("150.00"), 2, new BigDecimal("150")));
    }

    @Test
    void anEmptyBatchCannotBePlaced() {
        assertFalse(CollAgencyImportRules.check(List.of(), Set.of(), null, null, TODAY).canPlace());
    }
}
