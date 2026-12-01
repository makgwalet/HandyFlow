package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: consent review is tenant-scoped, and four shared CRM records carry a version (entity + migration). */
class CrmIntegrityWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");
    private static String read(String rel) throws Exception { return Files.readString(MAIN.resolve(rel)); }

    @Test
    void consentReviewCannotReachAnotherTenantsRecord() throws Exception {
        String s = read("application/internal/CustomerConsentService.java");
        assertThat(s).contains("consentRepository.findByIdAndTenant(tenantId, consentId)").doesNotContain("consentRepository.findById(");
        String repo = read("domain/repository/CustomerConsentRepository.java");
        int i = repo.indexOf("findByIdAndTenant");
        assertThat(repo.substring(repo.lastIndexOf("@Query", i), i)).contains("c.tenantId = :tenantId").contains("c.id = :id");
    }

    @Test
    void fourEntitiesHaveAVersionAndTheMigrationAddsTheColumns() throws Exception {
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1019__crm_optimistic_locking.sql"));
        for (String e : new String[]{"Opportunity:crm_opportunities", "Webhook:crm_webhooks", "Workflow:crm_workflows", "Campaign:crm_campaigns"}) {
            String[] p = e.split(":");
            assertThat(read("domain/model/" + p[0] + ".java")).as(p[0]).contains("@jakarta.persistence.Version").contains("private Long version;");
            assertThat(mig).as(p[1]).contains("ALTER TABLE " + p[1]);
        }
        assertThat(mig).contains("NOT NULL DEFAULT 0");
    }
}
