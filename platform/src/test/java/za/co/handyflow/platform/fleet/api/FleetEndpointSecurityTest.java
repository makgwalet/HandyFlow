package za.co.handyflow.platform.fleet.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * FLEET-04: structural security checks over the Fleet controllers (source scan, no Spring context).
 * Every authority an endpoint names must be seeded by a migration, and no write endpoint may be guarded by a read authority alone.
 */
class FleetEndpointSecurityTest {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/fleet/api");
    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    /** Key-authenticated ingest, public by design. */
    private static final Set<String> PUBLIC_CONTROLLERS = Set.of("TelematicsIngestController.java");
    private static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Patch|Delete)Mapping");
    private static final Pattern AUTHORITY = Pattern.compile("'(FLEET_[A-Z_]+)'");

    private List<Path> controllers() throws IOException {
        try (Stream<Path> s = Files.list(API)) {
            return s.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().collect(Collectors.toList());
        }
    }

    private String allMigrations() throws IOException {
        try (Stream<Path> s = Files.list(MIGRATIONS)) {
            StringBuilder b = new StringBuilder();
            for (Path p : s.filter(x -> x.toString().endsWith(".sql")).collect(Collectors.toList())) b.append(Files.readString(p)).append('\n');
            return b.toString();
        }
    }

    @Test
    void everyAuthorityNamedByAnEndpointIsSeeded() throws IOException {
        String sql = allMigrations();
        Set<String> used = new HashSet<>();
        for (Path c : controllers()) {
            Matcher m = AUTHORITY.matcher(Files.readString(c));
            while (m.find()) used.add(m.group(1));
        }
        List<String> missing = new ArrayList<>();
        for (String a : used) if (!sql.contains("'" + a + "'")) missing.add(a);
        assertThat(used).contains("FLEET_READ", "FLEET_MANAGE", "FLEET_ADMIN", "FLEET_TRIP_RECORD", "FLEET_WORKSHOP_MANAGE");
        assertThat(missing).as("authorities used by Fleet endpoints but not seeded by any migration").isEmpty();
    }

    @Test
    void everyEndpointIsGuardedAndWritesAreNotReadOnly() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path c : controllers()) {
            String name = c.getFileName().toString();
            if (PUBLIC_CONTROLLERS.contains(name)) continue;
            List<String> lines = Files.readAllLines(c);
            for (int i = 0; i < lines.size(); i++) {
                Matcher m = MAPPING.matcher(lines.get(i));
                if (!m.find()) continue;
                String verb = m.group(1);
                // the guard is on the mapping's own annotation block: look a few lines either side
                String block = String.join(" ", lines.subList(Math.max(0, i - 4), Math.min(lines.size(), i + 6)));
                int pre = block.indexOf("@PreAuthorize");
                if (pre < 0) { problems.add(name + ":" + (i + 1) + " has no @PreAuthorize"); continue; }
                String guard = block.substring(pre, Math.min(block.length(), pre + 220));
                guard = guard.substring(0, guard.indexOf(")\")") > 0 ? guard.indexOf(")\")") : guard.length());
                if (!verb.equals("Get")) {
                    Set<String> names = new HashSet<>();
                    Matcher a = AUTHORITY.matcher(guard);
                    while (a.find()) names.add(a.group(1));
                    if (names.equals(Set.of("FLEET_READ"))) problems.add(name + ":" + (i + 1) + " " + verb + " guarded by FLEET_READ only");
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void fleetManageStillOpensEveryNarrowedEndpoint() throws IOException {
        for (Path c : controllers()) {
            Matcher m = Pattern.compile("hasAnyAuthority\\(([^)]*)\\)").matcher(Files.readString(c));
            while (m.find()) {
                String list = m.group(1);
                if (list.contains("FLEET_") && !list.contains("FLEET_READ")) {
                    assertThat(list).as(c.getFileName() + " narrowed guard must keep FLEET_MANAGE").contains("'FLEET_MANAGE'");
                }
            }
        }
    }
}
