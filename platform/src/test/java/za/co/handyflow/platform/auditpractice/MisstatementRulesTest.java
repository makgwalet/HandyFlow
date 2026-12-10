package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.MisstatementRules;
import za.co.handyflow.platform.auditpractice.application.internal.MisstatementRules.*;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MisstatementRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aMisstatementNeedsADescriptionAKindAndAnEffect() {
        assertNull(MisstatementRules.bodyProblem("Cut-off error", "FACTUAL", d("-5000"), null));
        assertNull(MisstatementRules.bodyProblem("x", "PROJECTED", null, d("10")));
        assertNotNull(MisstatementRules.bodyProblem(" ", "FACTUAL", d("1"), null));
        assertNotNull(MisstatementRules.bodyProblem("x", "OTHER", d("1"), null));
        assertNotNull(MisstatementRules.bodyProblem("x", "FACTUAL", null, null));
    }

    @Test
    void resolvingNeedsManagementsResponse_andReopeningNeedsAReason() {
        assertNull(MisstatementRules.resolveProblem("IDENTIFIED", "UNADJUSTED", "Management considers it immaterial"));
        assertNotNull(MisstatementRules.resolveProblem("IDENTIFIED", "ADJUSTED", " "));
        assertNotNull(MisstatementRules.resolveProblem("ADJUSTED", "UNADJUSTED", "x"));
        assertNotNull(MisstatementRules.resolveProblem("IDENTIFIED", "WAIVED", "x"));
        assertNull(MisstatementRules.reopenProblem("UNADJUSTED", "Management has now agreed to adjust"));
        assertNotNull(MisstatementRules.reopenProblem("UNADJUSTED", ""));
        assertNotNull(MisstatementRules.reopenProblem("IDENTIFIED", "x"));
        assertNull(MisstatementRules.editProblem("IDENTIFIED"));
        assertNotNull(MisstatementRules.editProblem("ADJUSTED"));
    }

    @Test
    void summarySumsOnlyWhatWasLeftUncorrected_andSetsItBesideMateriality() {
        List<Item> items = List.of(
                new Item("UNADJUSTED", d("-30000"), d("-30000")),
                new Item("UNADJUSTED", d("10000"), d("0")),
                new Item("ADJUSTED", d("-999999"), d("0")),
                new Item("IDENTIFIED", d("500"), d("500")),
                new Item("UNADJUSTED", d("100"), null));
        Summary s = MisstatementRules.summarise(items, new Mat(d("100000"), d("75000"), d("5000")));
        assertEquals(1, s.identified());
        assertEquals(1, s.adjusted());
        assertEquals(3, s.unadjusted());
        assertEquals(0, d("-19900").compareTo(s.unadjustedProfitNet()));
        assertEquals(0, d("40100").compareTo(s.unadjustedProfitGross()));
        assertEquals(0, d("-30000").compareTo(s.unadjustedNetAssetsNet()));
        assertEquals(0, d("40100").compareTo(s.unadjustedAggregate()));
        assertEquals(2, s.belowTrivial());
        assertFalse(s.against().get(0).atOrAbove());
        assertFalse(s.against().get(1).atOrAbove());
        assertTrue(s.against().get(2).atOrAbove());
    }

    @Test
    void withoutMaterialityThereIsNothingToCompareWith() {
        Summary s = MisstatementRules.summarise(List.of(new Item("UNADJUSTED", d("5"), d("0"))), null);
        assertTrue(s.against().isEmpty());
        assertEquals(0, s.belowTrivial());
        assertEquals(0, MisstatementRules.summarise(List.of(), null).unadjusted());
    }
}
