package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: the Deleted tab lists only customers that can still be restored. */
class CrmDeletedListWiringTest {
    @Test void erasedCustomersAreNotOfferedForRestore() throws Exception {
        String repo = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("Page<Customer> findAllDeleted");
        String q = repo.substring(repo.lastIndexOf("@Query", i), i);
        assertThat(q).contains("c.deletedAt IS NOT NULL").contains("c.anonymisedAt IS NULL").contains("ORDER BY c.deletedAt DESC");
    }
}
