package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.CustomerType;

class CustomerFilterTest {
    @Test void noChoicesIsEmpty() {
        assertThat(CustomerFilter.NONE.isEmpty()).isTrue();
        assertThat(new CustomerFilter(null, null, null, false, null, "  ").isEmpty()).isTrue();
    }

    @Test void anyChoiceMakesItNonEmpty() {
        assertThat(new CustomerFilter(CustomerType.LEAD, null, null, false, null, null).isEmpty()).isFalse();
        assertThat(new CustomerFilter(null, null, UUID.randomUUID(), false, null, null).isEmpty()).isFalse();
        assertThat(new CustomerFilter(null, null, null, true, null, null).isEmpty()).isFalse();
        assertThat(new CustomerFilter(null, null, null, false, null, "vip").isEmpty()).isFalse();
    }

    @Test void tagIsMatchedTheWayItIsStored() {
        assertThat(new CustomerFilter(null, null, null, false, null, "  Big   Client ").cleanTag().equals("big client")).isTrue();
    }

    @Test void searchPatternMakesWildcardsLiteral() {
        assertThat(CustomerFilter.containsPattern(" Acme ").equals("%acme%")).isTrue();
        assertThat(CustomerFilter.containsPattern("50%_off").equals("%50\\%\\_off%")).isTrue();
        assertThat(CustomerFilter.containsPattern("a\\b").equals("%a\\\\b%")).isTrue();
        assertThat(CustomerFilter.containsPattern(null).isEmpty()).isTrue();
        assertThat(CustomerFilter.containsPattern("   ").isEmpty()).isTrue();
    }

    @Test void narrowsMeansASearchOrAnyChoice() {
        assertThat(CustomerFilter.NONE.narrows(null)).isFalse();
        assertThat(CustomerFilter.NONE.narrows("  ")).isFalse();
        assertThat(CustomerFilter.NONE.narrows("acme")).isTrue();
        assertThat(new CustomerFilter(CustomerType.LEAD, null, null, false, null, null).narrows(null)).isTrue();
    }

    @Test void listAndExportShareOneQueryAndTheExportIsAudited() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/";
        String svc = Files.readString(Path.of(base + "application/internal/CustomerService.java"));
        assertThat(svc.contains("CustomerFilterQuery.page(customerRepository, tenantId, f, search, owner,")).isTrue();
        String exp = Files.readString(Path.of(base + "application/internal/CustomerExportService.java"));
        assertThat(exp.contains("CustomerFilterQuery.page(customerRepository, tenantId, filter, search, me,")).isTrue();
        assertThat(exp.contains("FILTERED_MAX_ROWS = 50_000")).isTrue();
        assertThat(exp.contains("\"Filtered customers: \"")).isTrue();
        String ctl = Files.readString(Path.of(base + "api/CustomerExportController.java"));
        assertThat(ctl.contains("hasAuthority('CUSTOMER_EXPORT')")).isTrue();
        assertThat(ctl.contains("exportService.exportFilteredToCsv(tenantId, search, filter, null, response.getWriter())")).isTrue();
        assertThat(ctl.contains("exportService.exportActiveToCsv(tenantId, response.getWriter())")).isTrue();
    }

    @Test void searchIsWrittenTheWayTheTrigramIndexesAreBuilt() throws Exception {
        String repo = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("Page<Customer> findFiltered(");
        String q = repo.substring(repo.lastIndexOf("@Query(\"\"\"", i), i);
        assertThat(q.contains("LOWER(c.name) LIKE :term")).isTrue();
        assertThat(q.contains("LOWER(c.email) LIKE :term")).isTrue();
        assertThat(q.contains("c.phone LIKE :term")).isTrue();
        assertThat(q.contains("COALESCE")).isFalse();
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1022__crm_customer_search_indexes.sql"));
        assertThat(sql.contains("lower(name) gin_trgm_ops")).isTrue();
        assertThat(sql.contains("lower(email) gin_trgm_ops")).isTrue();
        assertThat(sql.contains("(phone gin_trgm_ops)")).isTrue();
        assertThat(sql.contains("EXCEPTION WHEN OTHERS")).isTrue();
    }

    @Test void queryAndControllerAreWired() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/";
        String repo = Files.readString(Path.of(base + "domain/repository/CustomerRepository.java"));
        assertThat(repo.contains("Page<Customer> findFiltered(")).isTrue();
        assertThat(repo.contains(":tag MEMBER OF c.tags")).isTrue();
        assertThat(repo.contains("c.deletedAt IS NULL\n              AND (:anyType = true")).isTrue();
        String svc = Files.readString(Path.of(base + "application/internal/CustomerService.java"));
        assertThat(svc.contains("if (f == null || f.isEmpty()) return getCustomers(tenantId, search, mine, pageable);")).isTrue();
        String ctl = Files.readString(Path.of(base + "api/CustomerController.java"));
        assertThat(ctl.contains("customerService.getCustomers(tenantId, search, mine, filter, pageable)")).isTrue();
    }
}
