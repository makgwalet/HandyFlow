package za.co.handyflow.platform.auditor;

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
 * The business side of the external audit must not be authorised by Internal Audit's permissions alone (audit finding F3): Internal Audit is
 * retiring AUDIT_MANAGE and AUDIT_ADMIN from roles, and that must not take external-audit access with it. Reads the controllers and the
 * migration (no Spring, no database).
 */
class ExternalAuditPermissionsTest {
    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/auditor/api");
    static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1202__external_audit_own_permissions.sql");
    static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    static final Pattern QUOTED = Pattern.compile("'([A-Z_]+)'");

    private static List<List<String>> rules() throws IOException {
        List<List<String>> all = new ArrayList<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = PRE_AUTH.matcher(Files.readString(f));
                while (m.find()) {
                    List<String> names = new ArrayList<>();
                    Matcher q = QUOTED.matcher(m.group(1));
                    while (q.find()) names.add(q.group(1));
                    all.add(names);
                }
            }
        }
        return all;
    }

    @Test
    void noBusinessSideEndpointAcceptsOnlyInternalAuditPermissions() throws IOException {
        int checked = 0;
        for (List<String> names : rules()) {
            if (names.contains("PORTAL_USER")) continue;
            checked++;
            assertTrue(names.stream().anyMatch(n -> n.startsWith("EXTERNAL_AUDIT_")), "needs an EXTERNAL_AUDIT_ permission: " + names);
        }
        assertTrue(checked > 20, "the scan really looked at the endpoints (" + checked + ")");
    }

    @Test
    void everyNewPermissionTheEndpointsNameIsCreatedByTheMigration() throws IOException {
        String sql = Files.readString(MIGRATION);
        for (List<String> names : rules()) {
            for (String n : names) {
                if (n.startsWith("EXTERNAL_AUDIT_") && !n.equals("EXTERNAL_AUDIT_INVITE")) assertTrue(sql.contains("'" + n + "'"), n + " is not created by V1202");
            }
        }
    }

    @Test
    void oldHoldersKeepTheirAccess() throws IOException {
        String sql = Files.readString(MIGRATION);
        for (String old : List.of("'AUDIT_MANAGE'", "'AUDIT_ADMIN'", "'EXTERNAL_AUDIT_INVITE'", "'AUDIT_EXTERNAL_SHARE'")) {
            assertTrue(sql.contains(old), "the migration copies access from " + old);
        }
    }
}
