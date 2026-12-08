package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Before AUDIT_MANAGE and AUDIT_ADMIN are taken off roles (docs/internalaudit/retire-legacy-permissions.sql), nothing may depend on them alone.
 * Reads the controllers, the migrations and the script (no database).
 *
 Since V1133 none do: {@link #STILL_ON_OLD_PERMISSION_ALONE} is 0, so adding an endpoint that takes only an old permission fails this test.
 * The script's endpoints_ready switch is kept as a deliberate second confirmation (screens and tenant roles are the person's to check).
 */
class AuditLegacyRetirementTest {
    static final int STILL_ON_OLD_PERMISSION_ALONE = 0;
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api");
    static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    static final Path SCRIPT = Path.of("../docs/internalaudit/retire-legacy-permissions.sql");
    static final Path CHECK = Path.of("../docs/internalaudit/check-legacy-readiness.sql");
    static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    static final Pattern QUOTED = Pattern.compile("'(AUDIT_[A-Z_]+)'");
    static final List<String> MANAGE_SPLIT = List.of("AUDIT_WORKPAPER_REVIEW", "AUDIT_RISK_OVERRIDE", "AUDIT_UNIVERSE_MANAGE", "AUDIT_RISK_REGISTER_MANAGE",
            "AUDIT_PLAN_MANAGE", "AUDIT_ENGAGEMENT_MANAGE", "AUDIT_TESTING_MANAGE", "AUDIT_WORKPAPER_MANAGE", "AUDIT_FINDING_MANAGE",
            "AUDIT_REPORT_MANAGE", "AUDIT_PROGRAMME_MANAGE", "AUDIT_QUALITY_MANAGE", "AUDIT_FOLLOWUP_MANAGE", "AUDIT_MONITORING_MANAGE", "AUDIT_ACTION_MANAGE");
    static final List<String> ADMIN_SPLIT = List.of("AUDIT_PLAN_APPROVE", "AUDIT_EVIDENCE_READ_LOG", "AUDIT_FINDING_CLOSE", "AUDIT_EXTERNAL_SHARE", "AUDIT_SETTINGS_MANAGE",
            "AUDIT_REPORT_ISSUE", "AUDIT_HEAD_APPROVE");

    @Test
    void theNumberOfEndpointsStillOnAnOldPermissionAloneIsPinned() throws IOException {
        int alone = 0, seen = 0;
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = PRE_AUTH.matcher(Files.readString(f));
                while (m.find()) {
                    List<String> names = new ArrayList<>();
                    Matcher q = QUOTED.matcher(m.group(1));
                    while (q.find()) names.add(q.group(1));
                    if (!names.contains("AUDIT_MANAGE") && !names.contains("AUDIT_ADMIN")) continue;
                    seen++;
                    boolean hasOther = names.stream().anyMatch(n -> !n.equals("AUDIT_MANAGE") && !n.equals("AUDIT_ADMIN") && !n.equals("AUDIT_READ"));
                    if (!hasOther) alone++;
                }
            }
        }
        assertTrue(seen > 80, "the scan really looked at the endpoints (" + seen + ")");
        assertEquals(STILL_ON_OLD_PERMISSION_ALONE, alone,
                "endpoints that accept only AUDIT_MANAGE or AUDIT_ADMIN (and AUDIT_READ). Update this number and 04-PERMISSION-PLAN.md when it changes.");
    }

    @Test
    void everyPermissionTheScriptNamesIsCreatedByAMigration() throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            for (Path f : files.filter(p -> p.getFileName().toString().matches("V(1096|1129|1133)__.*\\.sql")).toList()) all.append(Files.readString(f));
        }
        String sql = all.toString();
        for (String p : MANAGE_SPLIT) assertTrue(sql.contains("'" + p + "'"), p + " is not created by V1096, V1129 or V1133");
        for (String p : ADMIN_SPLIT) assertTrue(sql.contains("'" + p + "'"), p + " is not created by V1096, V1129 or V1133");
    }

    @Test
    void theScriptListsExactlyTheSplitPermissions() throws IOException {
        String s = Files.readString(SCRIPT), c = Files.readString(CHECK);
        for (String p : MANAGE_SPLIT) { assertTrue(s.contains("'" + p + "'"), p + " missing from the script"); assertTrue(c.contains("'" + p + "'"), p + " missing from the check"); }
        for (String p : ADMIN_SPLIT) { assertTrue(s.contains("'" + p + "'"), p + " missing from the script"); assertTrue(c.contains("'" + p + "'"), p + " missing from the check"); }
        assertTrue(s.contains("old.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN')"));
        assertFalse(s.contains("'AUDIT_READ'") && s.contains("DELETE FROM role_permissions rp") && s.indexOf("'AUDIT_READ'") < s.indexOf("DELETE FROM role_permissions rp"),
                "AUDIT_READ is never named in the removal");
    }

    @Test
    void theScriptIsADryRunByDefaultAndRefusesWithoutBothSwitches() throws IOException {
        String s = Files.readString(SCRIPT);
        assertTrue(s.contains("\\set apply off"), "dry run unless apply=on is given");
        assertTrue(s.contains("\\set endpoints_ready off"), "applying needs a second, explicit switch");
        assertTrue(s.contains("\\if :apply") && s.contains("\\if :endpoints_ready"));
        assertTrue(s.contains("ROLLBACK;") && s.contains("COMMIT;"));
        assertTrue(s.indexOf("\\if :endpoints_ready") > s.indexOf("\\if :apply"), "the commit sits behind both switches");
        assertEquals(1, s.split("COMMIT;", -1).length - 1, "one commit only");
    }

    @Test
    void theScriptOnlyRemovesRolePermissionRowsAndNeverDropsAnything() throws IOException {
        String s = Files.readString(SCRIPT);
        assertTrue(s.contains("DELETE FROM role_permissions"));
        assertFalse(s.contains("DELETE FROM permissions"), "the permission rows themselves stay");
        assertFalse(s.contains("DROP TABLE") || s.contains("DROP COLUMN") || s.contains("TRUNCATE"), "nothing is dropped");
        assertTrue(s.contains("legacy_skipped"), "a role missing a split permission is skipped and reported");
    }
}
