package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CrmMatchingIdsWiringTest {
    private static String src(String f) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + f));
    }

    @Test void idsComeFromTheListsOwnQueryAndAreCapped() throws Exception {
        String svc = src("application/internal/CustomerService.java");
        assertThat(svc.contains("MATCHING_IDS_MAX = 2000")).isTrue();
        assertThat(svc.contains("var p = getCustomers(tenantId, search, mine, f, PageRequest.of(page, 500,")).isTrue();
        assertThat(svc.contains("total > ids.size()")).isTrue();
    }

    @Test void endpointOnlyNeedsReadBecauseTheActionChecksItsOwnPermission() throws Exception {
        String ctl = src("api/CustomerController.java");
        int i = ctl.indexOf("@GetMapping(\"/matching-ids\")");
        assertThat(i > 0 && ctl.substring(i, i + 100).contains("hasAuthority('CUSTOMER_READ')")).isTrue();
        int j = ctl.indexOf("@PostMapping(\"/bulk\")");
        assertThat(j > 0 && ctl.substring(j, j + 100).contains("hasAuthority('CUSTOMER_UPDATE')")).isTrue();
    }
}
