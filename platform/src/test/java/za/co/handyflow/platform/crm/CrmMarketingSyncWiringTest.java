package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: Marketing's contact list leaves out people who withdrew consent and kept none active. */
class CrmMarketingSyncWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");

    @Test void syncListExcludesWithdrawnConsentOnly() throws Exception {
        String repo = Files.readString(MAIN.resolve("domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("findAllActiveWithEmailNotWithdrawn");
        String q = repo.substring(repo.lastIndexOf("@Query", i), i);
        assertThat(q).contains("c.tenantId = :tenantId").contains("c.deletedAt IS NULL").contains("c.email IS NOT NULL")
                .contains("w.withdrawnAt IS NOT NULL").contains("NOT EXISTS (SELECT 1 FROM CustomerConsent a").contains("a.withdrawnAt IS NULL")
                .contains("w.tenantId = c.tenantId").contains("a.tenantId = c.tenantId");
        String facade = Files.readString(MAIN.resolve("application/internal/CrmFacadeImpl.java"));
        String m = facade.substring(facade.indexOf("public List<CustomerSummary> findActiveCustomersWithEmail"));
        assertThat(m).contains("findAllActiveWithEmailNotWithdrawn(tenantId)");
    }
}
