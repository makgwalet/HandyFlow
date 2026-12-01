package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: handing out the next person in a round robin locks the rules, so two leads cannot get the same person. */
class CrmRoutingLockWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");

    @Test void assignmentPathsReadTheRulesUnderALock() throws Exception {
        String svc = Files.readString(MAIN.resolve("application/internal/LeadRoutingService.java"));
        String routeAll = svc.substring(svc.indexOf("public RouteRunResponse routeUnassigned"), svc.indexOf("public void routeNewLead"));
        String routeOne = svc.substring(svc.indexOf("public void routeNewLead"), svc.indexOf("private boolean assign("));
        assertThat(routeAll).contains("findAllActiveForUpdate(").doesNotContain("findAllActive(tenantId)");
        assertThat(routeOne).contains("findAllActiveForUpdate(").doesNotContain("findAllActive(tenantId)");
        String repo = Files.readString(MAIN.resolve("domain/repository/RoutingRuleRepository.java"));
        int i = repo.indexOf("findAllActiveForUpdate");
        String q = repo.substring(repo.lastIndexOf("@Lock", i), i);
        assertThat(q).contains("PESSIMISTIC_WRITE").contains("r.tenantId = :tenantId").contains("r.deletedAt IS NULL");
    }
}
