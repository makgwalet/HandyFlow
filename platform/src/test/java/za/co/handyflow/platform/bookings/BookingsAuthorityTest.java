package za.co.handyflow.platform.bookings;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Who may do what in Bookings, checked by reading the controllers (no Spring, no database), in the same way as ExternalAuditPermissionsTest.
 * It guards the rules set in BK-6a: every staff endpoint is protected, reading never lets anyone write, a practitioner (BOOKINGS_OWN) can
 * only run their own appointments, and the owner-only actions stay owner-only.
 */
class BookingsAuthorityTest {

    static final Path API = Path.of("src/main/java/za/co/handyflow/platform/bookings/api");
    static final Path ROLES = Path.of("src/main/resources/db/migration/V1304__bookings_roles.sql");
    static final Set<String> KNOWN = Set.of("BOOKINGS_READ", "BOOKINGS_OWN", "BOOKINGS_BOOK", "BOOKINGS_SETUP", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN", "INVOICE_CREATE");
    static final Set<String> OWN_MAY_WRITE = Set.of("/{id}/start", "/{id}/complete", "/{id}/no-show");

    static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\((.*?)\\))?\\s*$");
    static final Pattern PRE_AUTH = Pattern.compile("@PreAuthorize\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    static final Pattern QUOTED = Pattern.compile("'([A-Z_]+)'");
    static final Pattern PATH = Pattern.compile("\"([^\"]*)\"");

    record Endpoint(String file, String verb, String path, String rule) {
        List<String> names() {
            List<String> n = new ArrayList<>();
            Matcher q = QUOTED.matcher(rule == null ? "" : rule);
            while (q.find()) n.add(q.group(1));
            return n;
        }
        boolean writes() { return !verb.equals("Get"); }
        String label() { return file + " " + verb.toUpperCase() + " " + path; }
    }

    private static Path[] staffControllers() throws IOException {
        try (var s = Files.list(API)) {
            return s.filter(p -> p.toString().endsWith(".java") && !p.getFileName().toString().startsWith("Public")).sorted().toArray(Path[]::new);
        }
    }

    private static String classRule(String src) {
        int cls = src.indexOf("public class ");
        Matcher m = PRE_AUTH.matcher(src.substring(0, Math.max(cls, 0)));
        String last = null;
        while (m.find()) last = m.group(1);
        return last;
    }

    private static List<Endpoint> endpoints() throws IOException {
        List<Endpoint> all = new ArrayList<>();
        for (Path f : staffControllers()) {
            String src = Files.readString(f);
            String cls = classRule(src);
            String[] lines = src.split("\n");
            for (int i = 0; i < lines.length; i++) {
                Matcher m = MAPPING.matcher(lines[i].trim());
                if (!m.find()) continue;
                Matcher p = PATH.matcher(m.group(2) == null ? "" : m.group(2));
                String path = p.find() ? p.group(1) : "";
                String rule = cls;
                for (int j = i; j < Math.min(i + 6, lines.length) && !lines[j].contains(" public "); j++) {
                    Matcher a = PRE_AUTH.matcher(lines[j]);
                    if (a.find()) { rule = a.group(1); break; }
                }
                all.add(new Endpoint(f.getFileName().toString().replace(".java", ""), m.group(1), path, rule));
            }
        }
        return all;
    }

    @Test
    void theScanReallyFoundTheEndpoints() throws IOException {
        assertTrue(endpoints().size() >= 40, "found " + endpoints().size());
    }

    @Test
    void everyStaffEndpointIsProtected() throws IOException {
        for (Endpoint e : endpoints()) assertNotNull(e.rule(), e.label() + " has no @PreAuthorize");
    }

    @Test
    void onlyKnownAuthoritiesAreNamed() throws IOException {
        for (Endpoint e : endpoints()) {
            assertFalse(e.names().isEmpty(), e.label() + " names no authority");
            for (String n : e.names()) assertTrue(KNOWN.contains(n), e.label() + " names an unknown authority " + n);
        }
    }

    @Test
    void readingNeverLetsAnyoneWrite() throws IOException {
        for (Endpoint e : endpoints()) if (e.writes()) assertFalse(e.names().contains("BOOKINGS_READ"), e.label() + " lets a read-only user write");
    }

    @Test
    void aPractitionerCanOnlyRunTheirOwnAppointments() throws IOException {
        for (Endpoint e : endpoints()) {
            if (e.writes() && e.names().contains("BOOKINGS_OWN"))
                assertTrue(OWN_MAY_WRITE.contains(e.path()), e.label() + " lets a practitioner do more than start, complete or mark a no-show");
        }
    }

    @Test
    void ownersAndManagersKeepEveryWrite() throws IOException {
        for (Endpoint e : endpoints()) {
            if (e.file().equals("BookingPrivacyController") || !e.writes()) continue;
            assertTrue(e.names().contains("BOOKINGS_ADMIN"), e.label() + " would lock the owner out");
        }
    }

    @Test
    void privacyToolsAreOwnerOnly() throws IOException {
        List<Endpoint> privacy = endpoints().stream().filter(e -> e.file().equals("BookingPrivacyController")).toList();
        assertTrue(privacy.size() >= 5);
        for (Endpoint e : privacy) assertTrue(List.of("BOOKINGS_ADMIN").equals(e.names()), e.label() + " must need BOOKINGS_ADMIN only");
    }

    @Test
    void onlineSettingsCanOnlyBeChangedByTheOwner() throws IOException {
        var puts = endpoints().stream().filter(e -> e.file().equals("BookingOnlineSettingsController") && e.writes()).toList();
        assertFalse(puts.isEmpty());
        for (Endpoint e : puts) assertTrue(List.of("BOOKINGS_ADMIN").equals(e.names()), e.label() + " must need BOOKINGS_ADMIN only");
    }

    @Test
    void deletingAServiceOrPersonIsOwnerOnly() throws IOException {
        for (Endpoint e : endpoints()) {
            if (e.verb().equals("Delete") && (e.path().equals("/staff/{id}") || e.path().equals("/services/{id}")))
                assertTrue(List.of("BOOKINGS_ADMIN").equals(e.names()), e.label() + " must need BOOKINGS_ADMIN only");
        }
    }

    @Test
    void raisingAnInvoiceNeedsTheInvoicePermissionToo() throws IOException {
        var inv = endpoints().stream().filter(e -> e.path().equals("/{id}/invoice")).toList();
        assertEquals(1, inv.size());
        assertTrue(inv.get(0).names().contains("INVOICE_CREATE"));
        assertTrue(inv.get(0).rule().contains(" and "), "BOOK and INVOICE_CREATE must both be needed");
    }

    @Test
    void theReportShowsRevenueSoItIsForManagersAndOwnersOnly() throws IOException {
        var report = endpoints().stream().filter(e -> e.file().equals("BookingReportController")).toList();
        assertEquals(1, report.size());
        assertEquals(java.util.List.of("BOOKINGS_MANAGE", "BOOKINGS_ADMIN"), report.get(0).names());
        assertFalse(report.get(0).writes());
    }

    @Test
    void roomsAreSetUpByStaffWithSetupAndAnyoneWhoCanReadMayLookButNotChange() throws IOException {
        var rooms = endpoints().stream().filter(e -> e.file().equals("BookingRoomsController")).toList();
        assertEquals(5, rooms.size());
        for (Endpoint e : rooms) {
            if (e.writes()) assertTrue(List.of("BOOKINGS_SETUP", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN").equals(e.names()), e.label());
            else assertTrue(List.of("BOOKINGS_READ").equals(e.names()), e.label());
        }
    }

    @Test
    void thePublicControllerIsOpenOnlyUnderThePublicPath() throws IOException {
        String src = Files.readString(API.resolve("PublicBookingsController.java"));
        assertFalse(src.contains("@PreAuthorize"));
        Matcher m = Pattern.compile("@(?:Get|Post|Put|Delete|Patch)Mapping\\(\"([^\"]*)\"").matcher(src);
        int n = 0;
        while (m.find()) { n++; assertTrue(m.group(1).startsWith("/api/v1/public/"), "public endpoint outside /api/v1/public/: " + m.group(1)); }
        assertTrue(n >= 5, "the scan found the public endpoints (" + n + ")");
    }

    @Test
    void theNewPermissionsAreCreatedByTheMigration() throws IOException {
        Path sql = Files.exists(ROLES) ? ROLES : findRolesMigration();
        String s = Files.readString(sql);
        for (String n : List.of("BOOKINGS_BOOK", "BOOKINGS_SETUP", "BOOKINGS_OWN")) assertTrue(s.contains("'" + n + "'"), n + " is not created by the roles migration");
    }

    private static Path findRolesMigration() throws IOException {
        try (var s = Files.list(Path.of("src/main/resources/db/migration"))) {
            return s.filter(p -> p.getFileName().toString().startsWith("V1304__")).findFirst().orElseThrow();
        }
    }
}
