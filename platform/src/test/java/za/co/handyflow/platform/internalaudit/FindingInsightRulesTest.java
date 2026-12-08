package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.FindingInsightRules;
import za.co.handyflow.platform.internalaudit.application.internal.FindingInsightRules.Candidate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class FindingInsightRulesTest {
    private static Candidate c(String title, boolean area) { return new Candidate(UUID.randomUUID(), title, "Eng", "OPEN", area); }

    @Test
    void categoriesAreCheckedAndEmptyIsAllowed() {
        assertNull(FindingInsightRules.categoryProblem(null));
        assertNull(FindingInsightRules.categoryProblem(""));
        assertNull(FindingInsightRules.categoryProblem("PROCESS"));
        assertNotNull(FindingInsightRules.categoryProblem("process"));
        assertNotNull(FindingInsightRules.categoryProblem("NONSENSE"));
        assertEquals(7, FindingInsightRules.CATEGORIES.size());
    }

    @Test
    void severityGuideCoversEveryLevel() {
        assertEquals(java.util.List.of("CRITICAL", "HIGH", "MEDIUM", "LOW"), List.copyOf(FindingInsightRules.SEVERITY_GUIDE.keySet()));
    }

    @Test
    void aFindingCannotRepeatItselfOrALaterOne() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertNull(FindingInsightRules.repeatProblem(a, null, false));
        assertNotNull(FindingInsightRules.repeatProblem(a, a, true));
        assertNotNull(FindingInsightRules.repeatProblem(a, b, false));
        assertNull(FindingInsightRules.repeatProblem(a, b, true));
    }

    @Test
    void similarityIgnoresCaseFillerAndPlurals() {
        assertTrue(Math.abs(1.0 - FindingInsightRules.similarity("Missing approvals on purchase orders", "Purchase order approvals missing")) < 0.0001);
        assertTrue(Math.abs(0.0 - FindingInsightRules.similarity("Fuel stock variance", "User access reviews")) < 0.0001);
        assertTrue(Math.abs(0.0 - FindingInsightRules.similarity(null, "x")) < 0.0001);
    }

    @Test
    void suggestionsAreRankedAndSameAreaHelps() {
        var near = c("Purchase order approvals not performed", false);
        var nearSameArea = c("Purchase order approvals not performed", true);
        var far = c("Fuel dip readings not signed", true);
        var out = FindingInsightRules.suggest("Purchase order approvals bypassed", List.of(far, near, nearSameArea));
        assertEquals(2, out.size());
        assertEquals(nearSameArea.id(), out.get(0).id());
        assertTrue(out.get(0).score() > out.get(1).score());
    }

    @Test
    void sameAreaAloneIsNotEnough() {
        assertTrue(FindingInsightRules.suggest("Bank reconciliation late", List.of(c("Fuel dip readings not signed", true))).isEmpty());
    }

    @Test
    void atMostFiveSuggestions() {
        var list = new java.util.ArrayList<Candidate>();
        for (int i = 0; i < 9; i++) list.add(c("Supplier onboarding checks incomplete " + i, false));
        assertEquals(FindingInsightRules.MAX_SUGGESTIONS, FindingInsightRules.suggest("Supplier onboarding checks incomplete", list).size());
    }

    @Test
    void everyEngagementOrFindingRouteCallsTheGuard() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api/AuditFindingInsightController.java"));
        int engagement = 0, finding = 0;
        for (String part : s.split("(?=\\n    @(?:Get|Post|Put|Delete)Mapping)")) {
            var m = Pattern.compile("^\\n    @(?:Get|Post|Put|Delete)Mapping\\(\"([^\"]*)\"\\)").matcher(part);
            if (!m.find()) continue;
            if (m.group(1).startsWith("/engagements/{id}")) { assertTrue(part.contains("access.require(id)"), m.group(1)); engagement++; }
            if (m.group(1).startsWith("/findings/{id}")) { assertTrue(part.contains("access.requireFor(EngagementAccess.Kind.FINDING, id)"), m.group(1)); finding++; }
        }
        assertEquals(2, engagement);
        assertEquals(2, finding);
    }
}
