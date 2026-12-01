package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class CustomerSortRulesTest {
    private static List<String> order(PageRequest p) {
        List<String> out = new ArrayList<>();
        for (Sort.Order o : CustomerSortRules.sanitise(p).getSort()) out.add(o.getProperty() + " " + o.getDirection());
        return out;
    }

    @Test void noSortIsNameAscending() {
        assertThat(order(PageRequest.of(0, 10)).equals(List.of("name ASC"))).isTrue();
    }

    @Test void newestFirstKeepsNameAsTieBreak() {
        assertThat(order(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"))).equals(List.of("createdAt DESC", "name ASC"))).isTrue();
        assertThat(order(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "updatedAt"))).equals(List.of("updatedAt DESC", "name ASC"))).isTrue();
    }

    @Test void nameDescendingIsHonoured() {
        assertThat(order(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "name"))).equals(List.of("name DESC"))).isTrue();
    }

    @Test void unknownFieldsFallBackToName() {
        assertThat(order(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "taxNumber"))).equals(List.of("name ASC"))).isTrue();
        assertThat(order(PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "nope; drop"))).equals(List.of("name ASC"))).isTrue();
    }

    @Test void pagingIsKept() {
        var p = CustomerSortRules.sanitise(PageRequest.of(3, 25));
        assertThat(p.getPageNumber() == 3 && p.getPageSize() == 25).isTrue();
    }

    @Test void listUsesTheUnorderedQueryAndTheRule() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/";
        String svc = Files.readString(Path.of(base + "application/internal/CustomerService.java"));
        assertThat(svc.contains("findAllActiveSorted(tenantId, CustomerSortRules.sanitise(pageable))")).isTrue();
        assertThat(svc.contains("CustomerSortRules.sanitise(pageable)).map(this::toResponse)")).isTrue();
        String repo = Files.readString(Path.of(base + "domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("Page<Customer> findAllActiveSorted(");
        assertThat(i > 0 && !repo.substring(Math.max(0, i - 200), i).contains("ORDER BY")).isTrue();
    }
}
