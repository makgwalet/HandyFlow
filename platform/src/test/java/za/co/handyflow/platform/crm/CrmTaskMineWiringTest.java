package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: "my tasks" is chosen by the server, so the size cap applies to the person's own tasks. */
class CrmTaskMineWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");

    @Test void queriesAreTenantAndUserScoped() throws Exception {
        String repo = Files.readString(MAIN.resolve("domain/repository/CustomerFollowUpRepository.java"));
        for (String name : new String[]{"findOpenAssignedTo", "findCompletedSinceAssignedTo"}) {
            int i = repo.indexOf("List<CustomerFollowUp> " + name + "(");
            String q = repo.substring(repo.lastIndexOf("@Query", i), i);
            assertThat(q).as(name).contains("f.tenantId = :tenantId").contains("f.assignedTo = :userId");
        }
    }

    @Test void controllerAndServiceUseThem() throws Exception {
        String c = Files.readString(MAIN.resolve("api/CrmTaskController.java"));
        assertThat(c).contains("@RequestParam(defaultValue = \"false\") boolean mine").contains("taskService.list(TenantContext.getTenantIdAsObject(), done, me)");
        String s = Files.readString(MAIN.resolve("application/internal/CrmTaskService.java"));
        assertThat(s).contains("findOpenAssignedTo(").contains("findCompletedSinceAssignedTo(").contains("public TaskListResponse list(TenantId tenantId, boolean done) { return list(tenantId, done, null); }");
    }
}
