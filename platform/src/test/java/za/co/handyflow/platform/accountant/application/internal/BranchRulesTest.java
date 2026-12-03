package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BranchRulesTest {
    @Test void aBranchNeedsANameThatIsNotTakenIgnoringCase() {
        assertNull(BranchRules.nameProblem("Johannesburg", List.of("Cape Town")));
        assertNotNull(BranchRules.nameProblem("  ", List.of()));
        assertNotNull(BranchRules.nameProblem(null, List.of()));
        assertNotNull(BranchRules.nameProblem("cape town", List.of("Cape Town")));
        assertNotNull(BranchRules.nameProblem("x".repeat(121), List.of()));
        assertNull(BranchRules.nameProblem("x".repeat(120), List.of()));
    }

    @Test void theCodeIsOptionalShortAlphanumericAndUnique() {
        assertNull(BranchRules.codeProblem(null, List.of()));
        assertNull(BranchRules.codeProblem("  ", List.of()));
        assertNull(BranchRules.codeProblem("jhb", List.of("CPT")));
        assertNotNull(BranchRules.codeProblem("JHB-1", List.of()));
        assertNotNull(BranchRules.codeProblem("ABCDEFGHIJK", List.of()));
        assertNotNull(BranchRules.codeProblem("jhb", List.of("JHB")));
    }

    @Test void theCityIsLimited() {
        assertNull(BranchRules.cityProblem(null));
        assertNull(BranchRules.cityProblem("Durban"));
        assertNotNull(BranchRules.cityProblem("x".repeat(101)));
    }

    @Test void onlyAnEmptyBranchCanBeDeleted() {
        assertNull(BranchRules.deleteProblem(0));
        assertTrue(BranchRules.deleteProblem(1).contains("1 client."));
        assertTrue(BranchRules.deleteProblem(3).contains("3 clients"));
    }

    @Test void aSwitchedOffBranchTakesNoNewClients() {
        assertNull(BranchRules.assignProblem(true));
        assertNotNull(BranchRules.assignProblem(false));
    }
}
