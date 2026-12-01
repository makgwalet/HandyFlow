package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: the pipeline board is selected in SQL (open leads first, recent closed ones capped), not sorted in memory. */
class CrmPipelineWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");

    @Test void boardAsksForOpenAndRecentlyClosedLeadsWithCaps() throws Exception {
        String svc = Files.readString(MAIN.resolve("application/internal/CustomerService.java"));
        String m = svc.substring(svc.indexOf("public List<CustomerResponse> getPipeline("), svc.indexOf("public CustomerResponse getCustomer("));
        assertThat(m).contains("findOpenLeads(").contains("findClosedLeads(").contains("PIPELINE_OPEN_LIMIT").contains("PIPELINE_CLOSED_LIMIT")
                .doesNotContain("findAllActiveLeads").doesNotContain(".sorted(");
        assertThat(svc).contains("PIPELINE_OPEN_LIMIT = 1000").contains("PIPELINE_CLOSED_LIMIT = 200").contains("PIPELINE_CLOSED_DAYS = 90");
    }

    @Test void queriesAreTenantScopedAndSplitOpenFromClosed() throws Exception {
        String repo = Files.readString(MAIN.resolve("domain/repository/CustomerRepository.java"));
        for (String name : new String[]{"findOpenLeads", "findClosedLeads"}) {
            int i = repo.indexOf("List<Customer> " + name + "(");
            String q = repo.substring(repo.lastIndexOf("@Query", i), i);
            assertThat(q).as(name).contains("c.tenantId = :tenantId").contains("c.deletedAt IS NULL");
        }
        int o = repo.indexOf("List<Customer> findOpenLeads(");
        assertThat(repo.substring(repo.lastIndexOf("@Query", o), o)).contains("NOT IN (").contains("LeadStage.WON").contains("LeadStage.LOST").contains("ORDER BY c.createdAt DESC");
        int c = repo.indexOf("List<Customer> findClosedLeads(");
        assertThat(repo.substring(repo.lastIndexOf("@Query", c), c)).contains("c.pipelineStage = :stage").contains("c.updatedAt >= :since");
    }
}
