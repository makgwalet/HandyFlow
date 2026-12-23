package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Finer warehouse rights, slice 4 (V1488). Reads the source: each new right is accepted next to MANAGE and ADMIN on exactly the
 * endpoints that change locations, the floor map, replenishment rules or stock alerts; reading is untouched; deleting a location stays ADMIN.
 */
class WhseFinerRightsSlice4WiringTest {

    private static final String API = "src/main/java/za/co/handyflow/platform/warehousing/api/";
    private static final String MIGRATION = "src/main/resources/db/migration/V1488__warehousing_finer_rights_slice4.sql";

    private static String read(String path) throws IOException { return Files.readString(Path.of(path)); }

    /** One endpoint: its mapping line and the text of the rule that guards it (a named constant is replaced by its definition). */
    private record Endpoint(String mapping, String rule) {}

    private static List<Endpoint> endpoints(String file) throws IOException {
        String[] lines = read(API + file).split("\n");
        List<Endpoint> out = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].strip();
            if (!l.matches("@(Get|Post|Put|Delete)Mapping.*")) continue;
            String rule = null;
            for (int d = 1; d <= 4 && i + d < lines.length; d++) {
                String n = lines[i + d].strip();
                if (n.startsWith("@PreAuthorize(")) {
                    String inner = n.substring("@PreAuthorize(".length(), n.lastIndexOf(')'));
                    rule = inner.matches("[A-Z_]+") ? constant(file, inner) : n;
                    break;
                }
            }
            assertThat(rule).as("a rule on " + l + " in " + file).isNotNull();
            out.add(new Endpoint(l, rule));
        }
        return out;
    }

    private static String constant(String file, String name) throws IOException {
        for (String l : read(API + file).split("\n")) if (l.contains("String " + name + " =")) return l;
        throw new AssertionError(name);
    }

    private static boolean has(String rule, String right) { return rule.contains("'WAREHOUSING_" + right + "'"); }

    private static void everyChangeAccepts(String file, String right, int changes, int reads) throws IOException {
        int c = 0, r = 0;
        for (Endpoint e : endpoints(file)) {
            if (e.mapping().startsWith("@GetMapping")) {
                r++;
                assertThat(has(e.rule(), right)).as("read " + e.mapping()).isFalse();
                assertThat(has(e.rule(), "READ") && has(e.rule(), "MANAGE") && has(e.rule(), "ADMIN")).as("read keeps its old rights " + e.mapping()).isTrue();
            } else {
                c++;
                assertThat(has(e.rule(), right)).as(e.mapping()).isTrue();
                assertThat(has(e.rule(), "MANAGE") && has(e.rule(), "ADMIN")).as("old rights kept on " + e.mapping()).isTrue();
            }
        }
        assertThat(c).as(file + " changes").isEqualTo(changes);
        assertThat(r).as(file + " reads").isEqualTo(reads);
    }

    @Test
    void locationsOpensCreateChangeDeactivateAndReactivateButNotDelete() throws IOException {
        int accepted = 0;
        for (Endpoint e : endpoints("WhseLocationController.java")) {
            if (e.mapping().startsWith("@DeleteMapping")) {
                assertThat(has(e.rule(), "LOCATIONS")).isFalse();
                assertThat(has(e.rule(), "MANAGE")).isFalse();
                assertThat(has(e.rule(), "ADMIN")).isTrue();
            } else if (e.mapping().startsWith("@GetMapping")) {
                assertThat(has(e.rule(), "LOCATIONS")).isFalse();
            } else {
                accepted++;
                assertThat(has(e.rule(), "LOCATIONS") && has(e.rule(), "MANAGE") && has(e.rule(), "ADMIN")).as(e.mapping()).isTrue();
            }
        }
        assertThat(accepted).isEqualTo(4);
    }

    @Test
    void floorMapOpensEveryLayoutChange() throws IOException { everyChangeAccepts("WhseFloorMapController.java", "FLOOR_MAP", 7, 1); }

    @Test
    void replenishmentOpensRulesAndSync() throws IOException { everyChangeAccepts("WhseReplenController.java", "REPLENISHMENT", 3, 1); }

    @Test
    void alertsOpensAcknowledgeResolveAndThresholds() throws IOException { everyChangeAccepts("WhseStockAlertController.java", "ALERTS", 4, 2); }

    @Test
    void noRightLeaksIntoAnotherArea() throws IOException {
        String[][] own = {{"WhseLocationController.java", "LOCATIONS"}, {"WhseFloorMapController.java", "FLOOR_MAP"}, {"WhseReplenController.java", "REPLENISHMENT"}, {"WhseStockAlertController.java", "ALERTS"}};
        try (var files = Files.list(Path.of(API))) {
            for (Path p : files.toList()) {
                String name = p.getFileName().toString();
                String text = Files.readString(p);
                for (String[] o : own) if (!name.equals(o[0])) assertThat(text.contains("'WAREHOUSING_" + o[1] + "'")).as(o[1] + " in " + name).isFalse();
            }
        }
    }

    @Test
    void migrationCreatesTheFourRightsAndGrantsThemOnlyToManageAndAdminRoles() throws IOException {
        String m = read(MIGRATION).replaceAll("(?m)^--.*$", "");
        String insert = m.substring(m.indexOf("INSERT INTO permissions"), m.indexOf("ON CONFLICT (name)"));
        String update = m.substring(m.indexOf("FROM (VALUES"), m.indexOf("AS v(name"));
        for (String r : new String[]{"LOCATIONS", "FLOOR_MAP", "REPLENISHMENT", "ALERTS"}) {
            assertThat(insert.contains("'WAREHOUSING_" + r + "'")).as("insert " + r).isTrue();
            assertThat(update.contains("'WAREHOUSING_" + r + "'")).as("describe " + r).isTrue();
        }
        assertThat(m.contains("op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')")).isTrue();
        assertThat(m.contains("np.name IN ('WAREHOUSING_LOCATIONS', 'WAREHOUSING_FLOOR_MAP', 'WAREHOUSING_REPLENISHMENT', 'WAREHOUSING_ALERTS')")).isTrue();
        assertThat(m.contains("op.name IN ('WAREHOUSING_READ'")).isFalse();
        assertThat(m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(m.contains("ON CONFLICT DO NOTHING")).isTrue();
        assertThat(m.contains("WAREHOUSING_EXPORT")).isFalse();
    }
}
