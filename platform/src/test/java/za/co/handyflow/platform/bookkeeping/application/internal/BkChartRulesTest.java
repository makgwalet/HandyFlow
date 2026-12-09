package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Row;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.*;

class BkChartRulesTest {
    private static final Set<String> STANDARD = Set.of("1000", "1100", "1200", "1500", "2000", "2100", "2200", "3000", "3100", "4000", "4100", "5000", "6000", "6100", "6200", "6300");

    @Test void typeWordsFromOtherPackagesAreMapped() {
        assertEquals("ASSET", normaliseType("Current Assets"));
        assertEquals("LIABILITY", normaliseType("long-term liability"));
        assertEquals("REVENUE", normaliseType("Income"));
        assertEquals("EXPENSE", normaliseType("Cost of Sales"));
        assertEquals("EQUITY", normaliseType("capital"));
        assertNull(normaliseType("Mystery"));
        assertNull(normaliseType(null));
    }
    @Test void newAccountsAreAddedAndExistingOnesLeftAlone() {
        Result r = check(List.of(new Row("1000", "Bank renamed", "Asset", null), new Row("7000", "Depreciation", "Expense", null)), STANDARD);
        assertTrue(r.ready());
        assertEquals(List.of("1000"), r.alreadyThere());
        assertEquals(1, r.toAdd().size());
        assertEquals("OPERATING_EXPENSE", r.toAdd().get(0).subtype());
    }
    @Test void badRowsAreNamed() {
        assertTrue(check(List.of(new Row("bad code!", "X", "Asset", null)), STANDARD).problems().get(0).contains("must be 1 to 20"));
        assertTrue(check(List.of(new Row("7000", " ", "Asset", null)), STANDARD).problems().get(0).contains("needs a name"));
        assertTrue(check(List.of(new Row("7000", "X", "Mystery", null)), STANDARD).problems().get(0).contains("could not tell the account type"));
        assertTrue(check(List.of(new Row("7000", "X", "Asset", null), new Row("7000", "Y", "Asset", null)), STANDARD).problems().get(0).contains("more than once"));
    }
    @Test void nothingToAddIsNotReady() {
        Result r = check(List.of(new Row("1000", "Bank", "Asset", null)), STANDARD);
        assertFalse(r.ready());
        assertTrue(r.problems().get(0).contains("already on this client's chart"));
        assertFalse(check(List.of(), STANDARD).ready());
    }
    @Test void blankRowsAreIgnored() { assertTrue(check(List.of(new Row("", "", "", null), new Row("7000", "X", "Asset", null)), STANDARD).ready()); }

    @Test void everyTemplateIsCleanAndNeverClashesWithTheStandardChart() {
        for (BkChartTemplates.Template t : BkChartTemplates.ALL) {
            Result r = check(t.rows(), STANDARD);
            assertTrue(r.ready(), t.id() + " " + r.problems());
            assertTrue(r.alreadyThere().isEmpty(), t.id() + " clashes with " + r.alreadyThere());
            assertEquals(t.rows().size(), r.toAdd().size());
        }
        assertTrue(BkChartTemplates.find("retail").isPresent());
        assertTrue(BkChartTemplates.find("zzz").isEmpty());
    }
}
