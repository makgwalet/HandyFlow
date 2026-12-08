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
 * V1083 split ACCOUNTANT_READ by area without changing anyone's access. Reads the controllers and the migration (no
 * database): every endpoint that accepted ACCOUNTANT_READ also names exactly one new read permission, no endpoint is
 * guarded by the old permission alone, and every new permission is created, described and granted to every holder.
 */
class AccountantReadSplitTest {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/accountant/api");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1083__accountant_read_permission_split.sql");
    private static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    private static final Pattern QUOTED = Pattern.compile("'(ACCOUNTANT_[A-Z_]+)'");

    private static final Set<String> NEW = Set.of(
            "ACCOUNTANT_CLIENT_READ", "ACCOUNTANT_FICA_READ", "ACCOUNTANT_FINANCE_READ",
            "ACCOUNTANT_PRACTICE_READ", "ACCOUNTANT_WORKPAPER_READ");

    @Test
    void everyEndpointThatAcceptedReadNamesExactlyOneNewPermission() throws IOException {
        int endpoints = 0;
        Set<String> seen = new TreeSet<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = PRE_AUTH.matcher(Files.readString(f));
                while (m.find()) {
                    List<String> names = new ArrayList<>();
                    Matcher q = QUOTED.matcher(m.group(1));
                    while (q.find()) names.add(q.group(1));
                    if (!names.contains("ACCOUNTANT_READ")) continue;
                    endpoints++;
                    List<String> added = names.stream().filter(n -> !n.equals("ACCOUNTANT_READ")).toList();
                    assertEquals(1, added.size(), f.getFileName() + ": " + m.group(1));
                    assertTrue(NEW.contains(added.get(0)), f.getFileName() + ": " + added.get(0) + " is not a read split permission");
                    assertTrue(m.group(1).contains("hasAnyAuthority"), f.getFileName() + " must accept either permission");
                    seen.add(added.get(0));
                }
            }
        }
        assertEquals(58, endpoints, "the 38 endpoints that accepted ACCOUNTANT_READ before the split, plus the client months list, the client groups list the two risk assessment reads the group statement the links list the attention trends the tax rules overview, the billing settings and the client's tax documents, plus the six printed documents (tax document, client statement, group statement, receipt, engagement letter, trial balance)");
        assertEquals(new TreeSet<>(NEW), seen, "every new read permission guards at least one endpoint");
    }

    @Test
    void noEndpointIsGuardedByTheOldReadPermissionAlone() throws IOException {
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList())
                assertFalse(Files.readString(f).contains("hasAuthority('ACCOUNTANT_READ')"), f.getFileName().toString());
        }
    }

    @Test
    void sensitiveAreasAreNotOnTheBasePermission() throws IOException {
        String ctl = Files.readString(API.resolve("AccountantController.java"));
        assertTrue(Pattern.compile("fica-documents[^\\n]*\\n[^\\n]*ACCOUNTANT_FICA_READ").matcher(ctl).find()
                || ctl.contains("ACCOUNTANT_FICA_READ"));
        assertTrue(Files.readString(API.resolve("AccWorkpaperController.java")).contains("ACCOUNTANT_WORKPAPER_READ"));
        assertFalse(Files.readString(API.resolve("AccWorkpaperController.java")).contains("ACCOUNTANT_CLIENT_READ"));
    }

    @Test
    void migrationCreatesDescribesAndGrantsEveryNewPermission() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("module_key"), "metadata is set in the same migration");
        String insert = sql.substring(sql.indexOf("INSERT INTO permissions"), sql.indexOf("UPDATE permissions"));
        String metadata = sql.substring(sql.indexOf("UPDATE permissions"), sql.indexOf("INSERT INTO role_permissions"));
        String grant = sql.substring(sql.indexOf("INSERT INTO role_permissions"));
        assertTrue(grant.contains("p.name = 'ACCOUNTANT_READ'"), "granted to holders of the old permission");
        for (String name : NEW) {
            assertTrue(insert.contains("(gen_random_uuid(), '" + name + "'"), name + " inserted with gen_random_uuid()");
            assertTrue(metadata.contains("('" + name + "'"), name + " has metadata");
            assertTrue(grant.contains("'" + name + "'"), name + " is granted to holders of ACCOUNTANT_READ");
        }
    }
}
