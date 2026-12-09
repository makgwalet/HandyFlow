package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementRules;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EngagementRulesTest {

    @Test void periodMustNotEndBeforeItStarts() {
        assertNull(EngagementRules.periodProblem(LocalDate.of(2025, 3, 1), LocalDate.of(2026, 2, 28)));
        assertNotNull(EngagementRules.periodProblem(LocalDate.of(2026, 3, 1), LocalDate.of(2025, 2, 28)));
        assertNotNull(EngagementRules.periodProblem(null, LocalDate.now()));
    }

    @Test void statusMovesFollowTheLifecycle() {
        assertNull(EngagementRules.manualMoveProblem("ACCEPTED", "PLANNING"));
        assertNull(EngagementRules.manualMoveProblem("REVIEW", "FIELDWORK"));
        assertNotNull(EngagementRules.manualMoveProblem("PLANNING", "COMPLETED"));
        assertNotNull(EngagementRules.manualMoveProblem("PROPOSAL", "ACCEPTED"));          // only through the acceptance decision
        assertNotNull(EngagementRules.manualMoveProblem("ACCEPTANCE_PENDING", "ACCEPTED"));
        assertNotNull(EngagementRules.manualMoveProblem("DECLINED", "PLANNING"));
        assertNotNull(EngagementRules.manualMoveProblem("ARCHIVED", "COMPLETED"));
    }

    @Test void acceptanceNeedsAllAnswersAndANoteWhenHighRisk() {
        assertNull(EngagementRules.acceptanceSubmitProblem(true, true, true, true, "LOW", null));
        assertNotNull(EngagementRules.acceptanceSubmitProblem(true, null, true, true, "LOW", null));
        assertNotNull(EngagementRules.acceptanceSubmitProblem(true, true, true, true, "EXTREME", null));
        assertNotNull(EngagementRules.acceptanceSubmitProblem(true, true, true, true, "HIGH", " "));
        assertNull(EngagementRules.acceptanceSubmitProblem(true, true, true, true, "HIGH", "Listed group, new management"));
    }

    @Test void approverIsADifferentPersonWithAnApprovingRole() {
        assertNotNull(EngagementRules.approverProblem("u1", "u1", List.of("ENGAGEMENT_PARTNER")));   // maker cannot check
        assertNotNull(EngagementRules.approverProblem("u1", "u2", List.of("SENIOR_AUDITOR")));
        assertNull(EngagementRules.approverProblem("u1", "u2", List.of("SENIOR_AUDITOR", "ENGAGEMENT_PARTNER")));
        assertNotNull(EngagementRules.approverProblem("u1", null, List.of("FIRM_OWNER")));
    }

    @Test void approvalNeedsEveryAnswerYes() {
        assertNull(EngagementRules.approvalProblem(true, true, true, true));
        assertNotNull(EngagementRules.approvalProblem(true, true, true, false));
    }

    @Test void teamPlacesMatchFirmRoles() {
        assertNull(EngagementRules.teamRoleProblem("PARTNER", "ENGAGEMENT_PARTNER"));
        assertNotNull(EngagementRules.teamRoleProblem("PARTNER", "SENIOR_AUDITOR"));
        assertNull(EngagementRules.teamRoleProblem("SPECIALIST", "IT_AUDIT_SPECIALIST"));
        assertNull(EngagementRules.teamRoleProblem("QUALITY_REVIEWER", "INDEPENDENT_REVIEWER"));
        assertNotNull(EngagementRules.teamRoleProblem("QUALITY_REVIEWER", "AUDIT_ASSOCIATE"));
        assertNotNull(EngagementRules.teamRoleProblem("BOSS", "FIRM_OWNER"));
        assertNotNull(EngagementRules.teamRoleProblem("ASSOCIATE", "READ_ONLY_INSPECTOR"));
    }

    @Test void independenceDeclarationAndResolution() {
        assertNull(EngagementRules.independenceDeclareProblem("INDEPENDENT", null));
        assertNotNull(EngagementRules.independenceDeclareProblem("THREAT", " "));
        assertNull(EngagementRules.independenceDeclareProblem("THREAT", "Holds shares in the client"));
        assertNotNull(EngagementRules.independenceDeclareProblem("MAYBE", null));
        assertNotNull(EngagementRules.independenceResolveProblem("ACCEPTED_WITH_SAFEGUARDS", ""));
        assertNull(EngagementRules.independenceResolveProblem("ACCEPTED_WITH_SAFEGUARDS", "Shares sold"));
        assertNull(EngagementRules.independenceResolveProblem("REMOVE_FROM_TEAM", null));
        assertTrue(EngagementRules.cleared("INDEPENDENT", null));
        assertTrue(EngagementRules.cleared("THREAT", "ACCEPTED_WITH_SAFEGUARDS"));
        assertFalse(EngagementRules.cleared("THREAT", null));
        assertFalse(EngagementRules.cleared("THREAT", "REMOVE_FROM_TEAM"));
    }

    @Test void planningNeedsAPartnerAndClearedIndependence() {
        Map<String, String> ind = new LinkedHashMap<>();
        ind.put("Ann", "CLEARED");
        assertEquals(List.of("Add an engagement partner to the team"), EngagementRules.startBlockers(List.of("SENIOR"), ind));
        ind.put("Ben", "NOT_DECLARED");
        ind.put("Cleo", "OPEN_THREAT");
        List<String> b = EngagementRules.startBlockers(List.of("PARTNER", "SENIOR"), ind);
        assertEquals(2, b.size());
        assertTrue(b.get(0).contains("Ben") && b.get(1).contains("Cleo"));
        ind.put("Ben", "CLEARED"); ind.put("Cleo", "CLEARED");
        assertTrue(EngagementRules.startBlockers(List.of("PARTNER"), ind).isEmpty());
    }
}
