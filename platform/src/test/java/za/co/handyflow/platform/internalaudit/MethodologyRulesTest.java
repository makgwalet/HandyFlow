package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.MethodologyRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MethodologyRulesTest {
    @Test
    void versionsAndItemsAreChecked() {
        assertNull(MethodologyRules.versionProblem("v2", "Audit manual", null));
        assertNotNull(MethodologyRules.versionProblem(" ", "Audit manual", null));
        assertNotNull(MethodologyRules.versionProblem("v2", "", null));
        assertNotNull(MethodologyRules.versionProblem("x".repeat(31), "T", null));
        assertNull(MethodologyRules.itemProblem("3.1", "Planning memo", "Write one", "IIA 2200", "PLANNING"));
        assertNull(MethodologyRules.itemProblem("3.1", "Planning memo", null, null, "CLOSURE"));
        assertNotNull(MethodologyRules.itemProblem("3.1", "Planning memo", null, null, "OTHER"));
        assertNotNull(MethodologyRules.itemProblem("3.1", "Planning memo", null, null, null));
        assertNotNull(MethodologyRules.itemProblem("", "T", null, null, "PLANNING"));
    }

    @Test
    void onlyDraftsChangeAndPublishNeedsRequirements() {
        assertNull(MethodologyRules.editProblem("DRAFT"));
        assertNotNull(MethodologyRules.editProblem("PUBLISHED"));
        assertNotNull(MethodologyRules.editProblem("RETIRED"));
        assertNull(MethodologyRules.publishProblem("DRAFT", 3));
        assertNotNull(MethodologyRules.publishProblem("DRAFT", 0));
        assertNotNull(MethodologyRules.publishProblem("PUBLISHED", 3));
    }

    @Test
    void pinningFollowsThePublishedVersionOnlyAndNotAfterResultsExist() {
        assertNull(MethodologyRules.pinProblem("PUBLISHED", false));
        assertNotNull(MethodologyRules.pinProblem("PUBLISHED", true));
        assertNotNull(MethodologyRules.pinProblem("RETIRED", false));
        assertNotNull(MethodologyRules.pinProblem("DRAFT", false));
    }

    @Test
    void deviationsAndNotApplicableNeedAReason() {
        assertNull(MethodologyRules.checkProblem("DONE", null));
        assertNull(MethodologyRules.checkProblem("DEVIATION", "Not possible: system was down"));
        assertNotNull(MethodologyRules.checkProblem("DEVIATION", "short"));
        assertNotNull(MethodologyRules.checkProblem("NOT_APPLICABLE", null));
        assertNotNull(MethodologyRules.checkProblem("MAYBE", "long enough note here"));
        assertNotNull(MethodologyRules.checkProblem(null, null));
    }

    @Test
    void progressCountsEachOutcome() {
        var p = MethodologyRules.progress(List.of("a", "b", "c", "d"), Map.of("a", "DONE", "b", "DEVIATION", "c", "NOT_APPLICABLE"));
        assertEquals(4, p.total()); assertEquals(1, p.done()); assertEquals(1, p.deviations()); assertEquals(1, p.notApplicable()); assertEquals(1, p.open()); assertEquals(75, p.percentRecorded());
        assertEquals(0, MethodologyRules.progress(List.of(), Map.of()).percentRecorded());
    }

    @Test
    void migrationFreezesPublishedVersions() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1140__audit_methodology.sql"));
        assertTrue(sql.contains("cannot be edited") && sql.contains("cannot be deleted") && sql.contains("cannot be changed"));
        assertTrue(sql.contains("uq_audit_methodology_one_published"));
    }

    @Test
    void engagementRoutesCallTheScopingGuardAndStartPinsTheVersion() throws Exception {
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api/AuditMethodologyController.java"));
        int routes = 0;
        for (String part : c.split("(?=\\n    @(?:Get|Post|Put|Delete)Mapping)")) {
            var m = java.util.regex.Pattern.compile("^\\n    @(?:Get|Post|Put|Delete)Mapping\\(\"([^\"]*)\"\\)").matcher(part);
            if (m.find() && m.group(1).startsWith("/engagements/{id}")) { assertTrue(part.contains("access.require(id)"), m.group(1)); routes++; }
        }
        assertEquals(3, routes);
        assertTrue(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal/EngagementLifecycleService.java")).contains("methodology.pinIfMissing("));
    }

    @Test
    void closingIsOnlyHeldWhenTheSwitchIsOnAndRequirementsAreOpen() {
        assertNull(MethodologyRules.closeProblem(false, true, 5));
        assertNull(MethodologyRules.closeProblem(true, false, 5));
        assertNull(MethodologyRules.closeProblem(true, true, 0));
        assertTrue(MethodologyRules.closeProblem(true, true, 1).startsWith("1 methodology requirement has"));
        assertTrue(MethodologyRules.closeProblem(true, true, 3).startsWith("3 methodology requirements have"));
    }
}
