package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: every statement the Audit Practice services run against firm tables must be limited to the firm (tenant_id). */
class AuditPracticeTenantScopeTest {

    private static final Path DIR = Path.of("src/main/java/za/co/handyflow/platform/auditpractice/application/internal");
    private static final List<String> FILES = List.of("AuditPracticeService.java", "EngagementService.java", "EngagementWorkService.java", "RollForwardService.java", "MethodologyService.java", "PlanningService.java", "ProgrammeService.java", "AccountMapService.java", "PbcService.java", "WorkpaperService.java", "ConfirmationService.java", "SampleService.java", "TrialBalanceService.java", "FluxService.java", "JournalService.java", "MisstatementService.java", "RepresentationService.java", "ChecklistService.java", "QualityReviewService.java", "ReportService.java", "FileAssemblyService.java", "QualityManagementService.java", "InspectionService.java", "GroupComponentService.java", "TransparencyService.java", "TieOutService.java", "ClientLinkService.java", "ClientSharedService.java", "StatementService.java", "ReleaseService.java", "ConfirmationLinkService.java", "CodeAttemptGuard.java", "JointAuditService.java", "ProfileService.java", "IrregularityService.java", "CommunicationService.java", "TimeReportService.java", "AccessLogService.java", "ExportService.java", "EvidenceFileService.java", "SecurityIncidentService.java");
    // from "jdbc.query(" / "jdbc.update(" / "jdbc.queryForObject(" / the count(...) helper up to the end of the statement
    private static final Pattern CALL = Pattern.compile("(?:jdbc\\.(?:query|update|queryForObject)|\\bcount)\\((.*?)\\);", Pattern.DOTALL);
    // statements that are not about firm data
    private static final List<String> EXEMPT = List.of("pg_advisory_xact_lock", "sql, Integer.class, args");

    @Test void everyStatementIsLimitedToTheFirm() throws Exception {
        List<String> unscoped = new ArrayList<>();
        int checked = 0;
        for (String f : FILES) {
            String src = Files.readString(DIR.resolve(f));
            Matcher m = CALL.matcher(src);
            while (m.find()) {
                String stmt = m.group(1);
                if (EXEMPT.stream().anyMatch(stmt::contains)) continue;
                checked++;
                if (!stmt.contains("tenant_id")) unscoped.add(f + ": " + stmt.substring(0, Math.min(90, stmt.length())).replace('\n', ' '));
            }
        }
        assertTrue(checked >= 40, "expected to scan the services' statements, scanned " + checked);
        assertTrue(unscoped.isEmpty(), "statements without tenant_id: " + unscoped);
    }

    @Test void thereIsNoDeleteOfHistory() throws Exception {
        String src = Files.readString(DIR.resolve("EngagementService.java"));
        assertFalse(src.toLowerCase().contains("delete from ap_engagement_history"));
        assertFalse(src.toLowerCase().contains("update ap_engagement_history"));
    }
}
