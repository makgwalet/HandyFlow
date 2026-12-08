package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V1129 splits ten more permissions off AUDIT_MANAGE and AUDIT_ADMIN without changing anyone's access. Reads the migration and the controller
 * sources (no database) and checks: each new permission is created, has metadata, and is granted to every role holding the old one; and
 * every endpoint that accepts a new permission also still accepts the old one, never the new one alone.
 */
class AuditPermissionSecondSliceTest {
    static final Path MIG = Path.of("src/main/resources/db/migration/V1129__audit_permission_split_second_slice.sql");
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api");

    /** new permission -> the permission it was split from, and how many endpoints take it. */
    static final Map<String, String> FROM = new LinkedHashMap<>();
    static final Map<String, Integer> ENDPOINTS = new LinkedHashMap<>();
    static {
        String m = "AUDIT_MANAGE", a = "AUDIT_ADMIN";
        put("AUDIT_UNIVERSE_MANAGE", m, 4); put("AUDIT_RISK_REGISTER_MANAGE", m, 9); put("AUDIT_PLAN_MANAGE", m, 9);
        put("AUDIT_ENGAGEMENT_MANAGE", m, 11); put("AUDIT_TESTING_MANAGE", m, 6); put("AUDIT_WORKPAPER_MANAGE", m, 10);
        put("AUDIT_FINDING_MANAGE", m, 10); put("AUDIT_FINDING_CLOSE", a, 1); put("AUDIT_EXTERNAL_SHARE", a, 1); put("AUDIT_SETTINGS_MANAGE", a, 13);
    }
    static void put(String p, String from, int n) { FROM.put(p, from); ENDPOINTS.put(p, n); }

    @Test
    void everyNewPermissionIsCreatedGivenMetadataAndGranted() throws IOException {
        String sql = Files.readString(MIG);
        for (String p : FROM.keySet()) {
            assertTrue(sql.contains("(gen_random_uuid(), '" + p + "'"), p + " is not created");
            assertTrue(Pattern.compile("\\('" + p + "',\\s+'internal-audit'").matcher(sql).find(), p + " has no metadata");
        }
        for (String old : new String[]{"AUDIT_MANAGE", "AUDIT_ADMIN"}) {
            Matcher g = Pattern.compile("p\\.name = '" + old + "'\\s+JOIN permissions np ON np\\.name IN \\(([^)]*)\\)").matcher(sql);
            assertTrue(g.find(), "no grant from " + old);
            for (var e : FROM.entrySet()) assertEquals(e.getValue().equals(old), g.group(1).contains("'" + e.getKey() + "'"), e.getKey() + " grant from " + old);
        }
        assertTrue(sql.contains("ON CONFLICT DO NOTHING") && sql.contains("ON CONFLICT (name) DO NOTHING"), "must be re-runnable");
    }

    @Test
    void sensitiveOnesAreMarkedSensitive() throws IOException {
        String sql = Files.readString(MIG);
        for (String p : new String[]{"AUDIT_FINDING_CLOSE", "AUDIT_EXTERNAL_SHARE", "AUDIT_SETTINGS_MANAGE"})
            assertTrue(Pattern.compile("\\('" + p + "',\\s+'internal-audit',\\s+'[a-z-]+',\\s+'[A-Z_]+',\\s+'SENSITIVE'").matcher(sql).find(), p);
    }

    @Test
    void everyEndpointAcceptsTheNewPermissionTogetherWithTheOldOne() throws IOException {
        String all = allControllers();
        for (var e : FROM.entrySet()) {
            String p = e.getKey();
            Matcher any = Pattern.compile("@PreAuthorize\\(\"([^\"]*" + p + "[^\"]*)\"\\)").matcher(all);
            int n = 0;
            while (any.find()) {
                n++;
                assertEquals("hasAnyAuthority('" + e.getValue() + "', '" + p + "')", any.group(1), p + " must sit beside " + e.getValue());
            }
            assertEquals(ENDPOINTS.get(p).intValue(), n, p + " endpoint count");
        }
    }

    private static String allControllers() throws IOException {
        StringBuilder sb = new StringBuilder();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) sb.append(Files.readString(f)).append('\n');
        }
        return sb.toString();
    }
}
