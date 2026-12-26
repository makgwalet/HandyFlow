package za.co.handyflow.platform.agriculture.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AgricultureRoleTemplatesTest {

    private static final Set<String> KNOWN = Set.of("AGRICULTURE_READ", "AGRICULTURE_MANAGE", "AGRICULTURE_FINANCE", "AGRICULTURE_ADMIN",
            "AGRICULTURE_LIVESTOCK_MANAGE", "AGRICULTURE_CROP_MANAGE", "AGRICULTURE_FARM_SETUP_MANAGE", "AGRICULTURE_INVENTORY_MANAGE",
            "AGRICULTURE_COMPLIANCE_MANAGE", "AGRICULTURE_COST_MANAGE", "AGRICULTURE_SALES_MANAGE", "AGRICULTURE_CAPTURE",
            "AGRICULTURE_TASK_EXECUTE", "AGRICULTURE_TASK_MANAGE", "AGRICULTURE_BUDGET_MANAGE");

    @Test
    @DisplayName("every template names only Agriculture permissions that exist, and every template can read")
    void onlyKnownPermissions() {
        for (var t : AgricultureRoleTemplates.list()) {
            assertThat(KNOWN).as(t.key()).containsAll(t.permissions());
            assertThat(t.permissions()).as(t.key()).contains("AGRICULTURE_READ");
        }
    }

    @Test
    @DisplayName("the field worker can record and nothing else: no change, finance or admin permission")
    void fieldWorker() {
        assertThat(AgricultureRoleTemplates.all().get("FIELD_WORKER").permissions())
                .containsExactlyInAnyOrder("AGRICULTURE_READ", "AGRICULTURE_CAPTURE");
    }

    @Test
    @DisplayName("the farm manager has no cost, sales, finance or admin permission; farm accounts has no livestock, crop or set-up permission")
    void separation() {
        var manager = AgricultureRoleTemplates.all().get("FARM_MANAGER").permissions();
        assertThat(manager).doesNotContain("AGRICULTURE_COST_MANAGE", "AGRICULTURE_SALES_MANAGE", "AGRICULTURE_FINANCE", "AGRICULTURE_ADMIN");
        var accounts = AgricultureRoleTemplates.all().get("FARM_ACCOUNTS").permissions();
        assertThat(accounts).doesNotContain("AGRICULTURE_MANAGE", "AGRICULTURE_LIVESTOCK_MANAGE", "AGRICULTURE_CROP_MANAGE",
                "AGRICULTURE_FARM_SETUP_MANAGE", "AGRICULTURE_ADMIN");
    }

    @Test
    @DisplayName("only the owner template carries AGRICULTURE_ADMIN")
    void adminOnlyForOwner() {
        for (var t : AgricultureRoleTemplates.list()) {
            if (t.key().equals("AG_ADMIN")) assertThat(t.permissions()).contains("AGRICULTURE_ADMIN");
            else assertThat(t.permissions()).as(t.key()).doesNotContain("AGRICULTURE_ADMIN");
        }
    }

    @Test
    @DisplayName("every permission a template names is registered in a migration")
    void registered() throws IOException {
        StringBuilder sql = new StringBuilder();
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".sql")).toList()) sql.append(Files.readString(f));
        }
        List<String> missing = AgricultureRoleTemplates.list().stream().flatMap(t -> t.permissions().stream()).distinct()
                .filter(p -> !sql.toString().contains("'" + p + "'")).toList();
        assertThat(missing).isEmpty();
    }
}
