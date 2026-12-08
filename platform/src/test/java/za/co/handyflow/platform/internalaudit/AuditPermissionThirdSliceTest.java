package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V1133 splits eight more permissions off AUDIT_MANAGE and AUDIT_ADMIN so that no endpoint depends on an old one alone, without changing anyone's access.
 * Reads the migration and controller sources (no database).
 */
class AuditPermissionThirdSliceTest {
    static final Path MIG = Path.of("src/main/resources/db/migration/V1133__audit_permission_split_third_slice.sql");
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api");
    static final Map<String, Integer> ENDPOINTS = new LinkedHashMap<>();
    static {
        ENDPOINTS.put("AUDIT_REPORT_MANAGE", 12); ENDPOINTS.put("AUDIT_PROGRAMME_MANAGE", 3); ENDPOINTS.put("AUDIT_QUALITY_MANAGE", 4);
        ENDPOINTS.put("AUDIT_FOLLOWUP_MANAGE", 2); ENDPOINTS.put("AUDIT_MONITORING_MANAGE", 10); ENDPOINTS.put("AUDIT_ACTION_MANAGE", 5);
        ENDPOINTS.put("AUDIT_REPORT_ISSUE", 1);
    }

    @Test
    void everyNewPermissionIsCreatedAndHasMetadata() throws IOException {
        String sql = Files.readString(MIG);
        for (String p : List.of("AUDIT_REPORT_MANAGE", "AUDIT_PROGRAMME_MANAGE", "AUDIT_QUALITY_MANAGE", "AUDIT_FOLLOWUP_MANAGE", "AUDIT_MONITORING_MANAGE",
                "AUDIT_ACTION_MANAGE", "AUDIT_REPORT_ISSUE", "AUDIT_HEAD_APPROVE")) {
            assertTrue(sql.contains("(gen_random_uuid(), '" + p + "'"), p + " is not created");
            assertTrue(Pattern.compile("\\('" + p + "',\\s+'internal-audit'").matcher(sql).find(), p + " has no metadata");
        }
        for (String p : List.of("AUDIT_REPORT_ISSUE", "AUDIT_HEAD_APPROVE"))
            assertTrue(Pattern.compile("\\('" + p + "',\\s+'internal-audit',\\s+'[a-z-]+',\\s+'[A-Z_]+',\\s+'SENSITIVE'").matcher(sql).find(), p + " is sensitive");
        assertTrue(sql.contains("ON CONFLICT DO NOTHING") && sql.contains("ON CONFLICT (name) DO NOTHING"), "must be re-runnable");
    }

    @Test
    void grantsFollowTheOldPermissionsTheEndpointsAccepted() throws IOException {
        String sql = Files.readString(MIG);
        Matcher either = Pattern.compile("p\\.name IN \\('AUDIT_MANAGE', 'AUDIT_ADMIN'\\)\\s+JOIN permissions np ON np\\.name IN \\(([^)]*)\\)").matcher(sql);
        assertTrue(either.find());
        for (String p : List.of("AUDIT_REPORT_MANAGE", "AUDIT_PROGRAMME_MANAGE", "AUDIT_QUALITY_MANAGE", "AUDIT_FOLLOWUP_MANAGE", "AUDIT_MONITORING_MANAGE"))
            assertTrue(either.group(1).contains("'" + p + "'"), p);
        Matcher manage = Pattern.compile("p\\.name = 'AUDIT_MANAGE'\\s+JOIN permissions np ON np\\.name IN \\(([^)]*)\\)").matcher(sql);
        assertTrue(manage.find());
        assertEquals("'AUDIT_ACTION_MANAGE'", manage.group(1).trim());
        Matcher admin = Pattern.compile("p\\.name = 'AUDIT_ADMIN'\\s+JOIN permissions np ON np\\.name IN \\(([^)]*)\\)").matcher(sql);
        assertTrue(admin.find());
        assertTrue(admin.group(1).contains("'AUDIT_REPORT_ISSUE'") && admin.group(1).contains("'AUDIT_HEAD_APPROVE'"));
    }

    @Test
    void everyEndpointTakingANewPermissionAlsoTakesTheOldOne() throws IOException {
        Pattern pre = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
        Map<String, Integer> found = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = pre.matcher(Files.readString(f));
                while (m.find()) {
                    String a = m.group(1);
                    for (String p : ENDPOINTS.keySet()) {
                        if (!a.contains("'" + p + "'")) continue;
                        found.merge(p, 1, Integer::sum);
                        assertTrue(a.contains("'AUDIT_MANAGE'") || a.contains("'AUDIT_ADMIN'"), p + " must be accepted together with an old permission: " + a);
                    }
                }
            }
        }
        for (var e : ENDPOINTS.entrySet()) assertEquals(e.getValue(), found.getOrDefault(e.getKey(), 0), e.getKey() + " endpoint count");
    }
}
