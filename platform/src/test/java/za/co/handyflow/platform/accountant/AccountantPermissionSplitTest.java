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
 * V1082 split ACCOUNTANT_WRITE into one permission per kind of work without changing anyone's access. This reads the
 * controllers and the migration (no database) and checks the two promises: every endpoint that accepted
 * ACCOUNTANT_WRITE also names exactly one new permission, and every new permission is created, given metadata, and
 * granted to every role that holds ACCOUNTANT_WRITE.
 */
class AccountantPermissionSplitTest {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/accountant/api");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1082__accountant_permission_split.sql");
    private static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    private static final Pattern QUOTED = Pattern.compile("'(ACCOUNTANT_[A-Z_]+)'");

    private static final Set<String> NEW = Set.of(
            "ACCOUNTANT_CLIENT_WRITE", "ACCOUNTANT_PORTAL_MANAGE", "ACCOUNTANT_PRACTICE_MANAGE", "ACCOUNTANT_FICA_WRITE",
            "ACCOUNTANT_FICA_APPROVE", "ACCOUNTANT_TAX_WRITE", "ACCOUNTANT_JOURNAL_WRITE", "ACCOUNTANT_JOURNAL_POST",
            "ACCOUNTANT_BILLING_WRITE", "ACCOUNTANT_PAYMENT_RECORD", "ACCOUNTANT_TIME_WRITE", "ACCOUNTANT_ENGAGEMENT_WRITE",
            "ACCOUNTANT_WORKPAPER_WRITE", "ACCOUNTANT_WORKPAPER_REVIEW");

    @Test
    void everyEndpointThatAcceptedWriteNamesExactlyOneNewPermission() throws IOException {
        int endpoints = 0;
        Set<String> seen = new TreeSet<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = PRE_AUTH.matcher(Files.readString(f));
                while (m.find()) {
                    List<String> names = new ArrayList<>();
                    Matcher q = QUOTED.matcher(m.group(1));
                    while (q.find()) names.add(q.group(1));
                    if (!names.contains("ACCOUNTANT_WRITE")) continue;
                    endpoints++;
                    List<String> added = names.stream().filter(n -> !n.equals("ACCOUNTANT_WRITE")).toList();
                    assertEquals(1, added.size(), f.getFileName() + ": " + m.group(1));
                    assertTrue(NEW.contains(added.get(0)), f.getFileName() + ": " + added.get(0) + " is not a split permission");
                    assertTrue(m.group(1).contains("hasAnyAuthority"), f.getFileName() + " must accept either permission");
                    seen.add(added.get(0));
                }
            }
        }
        assertEquals(55, endpoints, "the 47 endpoints that accepted ACCOUNTANT_WRITE before the split, plus the four client-group changes and two link changes");
        // Marking reviewed is one of several steps behind the workpaper status endpoint, so that permission is checked in
        // the controller/service rather than in the annotation.
        Set<String> onEndpoints = new TreeSet<>(NEW);
        onEndpoints.remove("ACCOUNTANT_WORKPAPER_REVIEW");
        assertEquals(onEndpoints, seen, "every other new permission guards at least one endpoint");
        assertTrue(Files.readString(API.resolve("AccWorkpaperController.java")).contains("ACCOUNTANT_WORKPAPER_REVIEW"));
    }

    @Test
    void noEndpointIsGuardedByTheOldPermissionAlone() throws IOException {
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList())
                assertFalse(Files.readString(f).contains("hasAuthority('ACCOUNTANT_WRITE')"), f.getFileName().toString());
        }
    }

    @Test
    void migrationCreatesDescribesAndGrantsEveryNewPermission() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("module_key"), "metadata is set in the same migration");
        String insert = sql.substring(sql.indexOf("INSERT INTO permissions"), sql.indexOf("UPDATE permissions"));
        String metadata = sql.substring(sql.indexOf("UPDATE permissions"), sql.indexOf("INSERT INTO role_permissions"));
        String grant = sql.substring(sql.indexOf("INSERT INTO role_permissions"));
        assertTrue(grant.contains("p.name = 'ACCOUNTANT_WRITE'"), "granted to holders of the old permission");
        for (String name : NEW) {
            assertTrue(insert.contains("gen_random_uuid(), '" + name + "'"), name + " is created");
            assertTrue(metadata.contains("('" + name + "'"), name + " has metadata");
            assertTrue(grant.contains("'" + name + "'"), name + " is granted to every ACCOUNTANT_WRITE holder");
        }
        assertEquals(NEW.size(), insert.split("gen_random_uuid\\(\\), '", -1).length - 1);
    }
}
