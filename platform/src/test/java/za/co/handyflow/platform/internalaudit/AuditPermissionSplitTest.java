package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AuditPermissionRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V1096 splits four permissions off AUDIT_MANAGE and AUDIT_ADMIN without changing anyone's access. Reads the migration and the controller
 * source (no database) and checks: each new permission is created, has metadata, and is granted to every role holding the old one; each
 * endpoint accepts the new permission or the old one; and the per-action rule for workpaper steps.
 */
class AuditPermissionSplitTest {
    static final Path MIG = Path.of("src/main/resources/db/migration/V1096__audit_permission_split_first_slice.sql");
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api");

    @Test
    void everyNewPermissionIsCreatedGivenMetadataAndGranted() throws IOException {
        String sql = Files.readString(MIG);
        for (String p : List.of("AUDIT_WORKPAPER_REVIEW", "AUDIT_RISK_OVERRIDE", "AUDIT_PLAN_APPROVE", "AUDIT_EVIDENCE_READ_LOG")) {
            assertTrue(sql.contains("(gen_random_uuid(), '" + p + "'"), p + " is not created");
            assertTrue(java.util.regex.Pattern.compile("\\('" + p + "',\\s+'internal-audit'").matcher(sql).find(), p + " has no metadata");
        }
        assertTrue(sql.contains("p.name = 'AUDIT_MANAGE'") && sql.contains("'AUDIT_WORKPAPER_REVIEW', 'AUDIT_RISK_OVERRIDE'"));
        assertTrue(sql.contains("p.name = 'AUDIT_ADMIN'") && sql.contains("'AUDIT_PLAN_APPROVE', 'AUDIT_EVIDENCE_READ_LOG'"));
        assertTrue(sql.contains("ON CONFLICT DO NOTHING"), "must be re-runnable");
    }

    @Test
    void endpointsAcceptTheNewPermissionOrTheOldOne() throws IOException {
        String main = Files.readString(API.resolve("InternalAuditController.java"));
        assertTrue(main.contains("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_REVIEW')"));
        assertTrue(main.contains("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_OVERRIDE')"));
        assertTrue(main.contains("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')"));
        assertTrue(Files.readString(API.resolve("AuditEvidenceController.java")).contains("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_EVIDENCE_READ_LOG')"));
    }

    @Test
    void managersCanDoEveryWorkpaperStep() {
        for (String a : List.of("PREPARE", "REVIEW", "SIGN_OFF", "REOPEN"))
            assertTrue(AuditPermissionRules.mayDoWorkpaperAction(a, Set.of("AUDIT_MANAGE")), a);
    }

    @Test
    void aReviewerCanReviewAndSignOffButNotPrepareOrReopen() {
        Set<String> reviewer = Set.of("AUDIT_WORKPAPER_REVIEW");
        assertTrue(AuditPermissionRules.mayDoWorkpaperAction("REVIEW", reviewer));
        assertTrue(AuditPermissionRules.mayDoWorkpaperAction("SIGN_OFF", reviewer));
        assertFalse(AuditPermissionRules.mayDoWorkpaperAction("PREPARE", reviewer));
        assertFalse(AuditPermissionRules.mayDoWorkpaperAction("REOPEN", reviewer));
        assertFalse(AuditPermissionRules.mayDoWorkpaperAction("REVIEW", Set.of("AUDIT_READ")));
    }
}
