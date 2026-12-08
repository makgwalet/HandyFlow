package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccessRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class EngagementAccessRulesTest {
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api");

    @Test
    void offMeansEveryoneSees() { assertTrue(EngagementAccessRules.mayView(false, false, false, false)); }

    @Test
    void onMeansOnlyAssignedCreatorOrHeadOfAudit() {
        assertFalse(EngagementAccessRules.mayView(true, false, false, false));
        assertTrue(EngagementAccessRules.mayView(true, false, true, false));
        assertTrue(EngagementAccessRules.mayView(true, false, false, true));
        assertTrue(EngagementAccessRules.mayView(true, true, false, false));
    }

    @Test
    void headOfAuditPermissionsSeeAll() {
        assertTrue(EngagementAccessRules.seesAll(List.of("AUDIT_READ", "AUDIT_ADMIN")));
        assertTrue(EngagementAccessRules.seesAll(List.of("AUDIT_HEAD_APPROVE")));
        assertFalse(EngagementAccessRules.seesAll(List.of("AUDIT_READ", "AUDIT_MANAGE")));
        assertFalse(EngagementAccessRules.seesAll(null));
    }

    /** Every route under an engagement calls the guard as its first statement. Counts them, so a new route without it is noticed. */
    @Test
    void everyEngagementRouteCallsTheGuard() throws IOException {
        int guarded = 0;
        for (String f : List.of("InternalAuditController", "AuditEngagementSummaryController", "AuditProgrammeController", "AuditFollowUpController", "AuditEngagementLifecycleController")) {
            String s = Files.readString(API.resolve(f + ".java"));
            for (String part : s.split("(?=\\n    @(?:Get|Post|Put|Delete)Mapping)")) {
                Matcher m = Pattern.compile("^\\n    @(?:Get|Post|Put|Delete)Mapping\\(\"([^\"]*)\"\\)").matcher(part);
                if (!m.find()) continue;
                String path = m.group(1);
                boolean engagementRoute = f.equals("InternalAuditController") ? path.matches("/engagements/\\{id\\}.*")
                        : (f.equals("AuditEngagementSummaryController") || f.equals("AuditEngagementLifecycleController")) ? true
                        : f.equals("AuditProgrammeController") ? path.startsWith("/engagements/{engagementId}")
                        : path.contains("{engagementId}");
                if (!engagementRoute) continue;
                assertTrue(part.contains("access.require("), f + " " + path + " has no engagement guard");
                guarded++;
            }
        }
        assertEquals(16 + 2 + 4 + 2 + 6, guarded);
    }

    /** Routes opened by the id of something inside an engagement call requireFor. Counts them per controller, so a new one without it is noticed. */
    @Test
    void routesOpenedByAnInnerIdCallTheGuard() throws IOException {
        var expected = new java.util.LinkedHashMap<String, Integer>();
        expected.put("InternalAuditController", 15); expected.put("AuditActionPlanController", 6); expected.put("AuditActionExtensionController", 5);
        expected.put("WorkpaperReviewController", 8); expected.put("AuditEvidenceController", 2); expected.put("AuditWorkpaperDownloadController", 1);
        expected.put("AuditReportController", 11); expected.put("AuditQualityController", 4);
        for (var e : expected.entrySet()) {
            String s = Files.readString(API.resolve(e.getKey() + ".java"));
            assertEquals((int) e.getValue(), s.split("access\\.requireFor\\(", -1).length - 1, e.getKey());
        }
    }

    /** The views that gather things from many engagements ask for the visible set. */
    @Test
    void aggregateViewsAskForTheVisibleEngagements() throws IOException {
        Path app = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal");
        for (String f : List.of("InternalAuditDashboardService", "AuditActivityService", "AuditMyTasksService"))
            assertTrue(Files.readString(app.resolve(f + ".java")).contains("access.visibleIds()"), f);
        assertTrue(Files.readString(API.resolve("AuditMonitoringController.java")).contains("access.requireFor(EngagementAccess.Kind.FINDING"));
    }
}
