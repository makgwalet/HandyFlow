package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Before ACCOUNTANT_WRITE and ACCOUNTANT_READ are taken off roles (docs/accountant/retire-legacy-permissions.sql), nothing
 * may depend on them alone. Reads the controllers and the script (no database).
 */
class AccountantLegacyRetirementTest {
    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/accountant/api");
    private static final Path SCRIPT = Path.of("../docs/accountant/retire-legacy-permissions.sql");
    private static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    private static final Pattern QUOTED = Pattern.compile("'(ACCOUNTANT_[A-Z_]+)'");

    @Test void noEndpointDependsOnAnOldPermissionAlone() throws IOException {
        int checked = 0;
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = PRE_AUTH.matcher(Files.readString(f));
                while (m.find()) {
                    List<String> names = new ArrayList<>();
                    Matcher q = QUOTED.matcher(m.group(1));
                    while (q.find()) names.add(q.group(1));
                    if (!names.contains("ACCOUNTANT_WRITE") && !names.contains("ACCOUNTANT_READ")) continue;
                    checked++;
                    assertTrue(names.stream().anyMatch(n -> !n.equals("ACCOUNTANT_WRITE") && !n.equals("ACCOUNTANT_READ")),
                            f.getFileName() + " would lock everyone out once the old permission is retired: " + m.group(1));
                }
            }
        }
        assertTrue(checked > 80, "the scan really looked at the endpoints (" + checked + ")");
    }

    @Test void theRetirementScriptIsADryRunByDefaultAndOnlyRemovesRolePermissionRows() throws IOException {
        String s = Files.readString(SCRIPT);
        assertTrue(s.contains("\\set apply off"), "dry run unless apply=on is given");
        assertTrue(s.contains("ROLLBACK;") && s.contains("COMMIT;"));
        assertTrue(s.contains("DELETE FROM role_permissions"));
        assertFalse(s.contains("DELETE FROM permissions"), "the permission rows themselves stay");
        assertFalse(s.contains("DROP "), "nothing is dropped");
        assertFalse(s.contains("DELETE FROM roles"));
        assertTrue(s.contains("legacy_skipped"), "roles missing a split permission are skipped, not stripped");
    }

    @Test void theScriptNamesAll14WriteAnd5ReadPermissionsTheSplitCreated() throws IOException {
        String s = Files.readString(SCRIPT);
        Set<String> names = new TreeSet<>();
        Matcher q = QUOTED.matcher(s);
        while (q.find()) names.add(q.group(1));
        for (String n : List.of("ACCOUNTANT_CLIENT_WRITE", "ACCOUNTANT_PORTAL_MANAGE", "ACCOUNTANT_PRACTICE_MANAGE", "ACCOUNTANT_FICA_WRITE",
                "ACCOUNTANT_FICA_APPROVE", "ACCOUNTANT_TAX_WRITE", "ACCOUNTANT_JOURNAL_WRITE", "ACCOUNTANT_JOURNAL_POST", "ACCOUNTANT_BILLING_WRITE",
                "ACCOUNTANT_PAYMENT_RECORD", "ACCOUNTANT_TIME_WRITE", "ACCOUNTANT_ENGAGEMENT_WRITE", "ACCOUNTANT_WORKPAPER_WRITE", "ACCOUNTANT_WORKPAPER_REVIEW",
                "ACCOUNTANT_CLIENT_READ", "ACCOUNTANT_FICA_READ", "ACCOUNTANT_FINANCE_READ", "ACCOUNTANT_PRACTICE_READ", "ACCOUNTANT_WORKPAPER_READ"))
            assertTrue(names.contains(n), n);
    }
}
