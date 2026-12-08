package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class FleetRoleTemplatesTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    @Test
    void everyPermissionInATemplateIsSeededByAMigration() throws IOException {
        String sql;
        try (Stream<Path> s = Files.list(MIGRATIONS)) {
            StringBuilder b = new StringBuilder();
            for (Path p : s.filter(x -> x.toString().endsWith(".sql")).collect(Collectors.toList())) b.append(Files.readString(p)).append('\n');
            sql = b.toString();
        }
        for (var t : FleetRoleTemplates.list()) {
            for (String perm : t.permissions()) {
                assertThat(sql).as("%s uses %s", t.key(), perm).contains("'" + perm + "'");
            }
        }
    }

    @Test
    void noTemplateHoldsAConflictingPair() {
        for (var t : FleetRoleTemplates.list()) {
            assertThat(FleetRoleTemplates.conflictsIn(t.permissions())).as(t.key()).isEmpty();
        }
    }

    @Test
    void everyTemplateCanReadAndNoneUsesTheOldAllInPermission() {
        for (var t : FleetRoleTemplates.list()) {
            assertThat(t.permissions()).as(t.key()).contains("FLEET_READ").doesNotContain("FLEET_MANAGE");
        }
    }

    @Test
    void theDriverTemplateCannotSeeFullIdsOrManageTheWorkshop() {
        var driver = FleetRoleTemplates.all().get("DRIVER");
        assertThat(PersonalIdMask.canSeeFull(driver.permissions())).isFalse();
        assertThat(driver.permissions()).doesNotContain("FLEET_WORKSHOP_MANAGE", "FLEET_ADMIN");
        assertThat(FleetRoleTemplates.all().get("FLEET_VIEWER").permissions()).containsExactly("FLEET_READ");
    }

    @Test
    void theConflictIsDetected() {
        assertThat(FleetRoleTemplates.conflictsIn(Set.of("FLEET_WORKSHOP_MANAGE", "FLEET_ADMIN", "FLEET_READ"))).hasSize(1);
    }
}
