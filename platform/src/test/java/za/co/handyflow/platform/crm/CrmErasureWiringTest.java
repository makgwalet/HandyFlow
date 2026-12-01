package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: erasure wipes every personal field, needs its own permission and a typed name, and an erased customer cannot be restored. */
class CrmErasureWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");
    private static String read(String rel) throws Exception { return Files.readString(MAIN.resolve(rel)); }

    @Test void entityWipesEveryPersonalField() throws Exception {
        String s = read("domain/model/Customer.java");
        String body = s.substring(s.indexOf("public void anonymise("), s.indexOf("public void softDelete("));
        for (String f : new String[]{"this.name =", "this.email = null", "this.phone = null", "this.address = null", "this.taxNumber = null",
                "this.notes = null", "this.customValues = null", "this.lostNote = null", "this.tags.clear()", "this.anonymisedAt ="}) {
            assertThat(body).as(f).contains(f);
        }
    }

    @Test void serviceScrubsEverythingThatHangsOffTheCustomerAndIsTenantScoped() throws Exception {
        String s = read("application/internal/CustomerErasureService.java");
        for (String t : new String[]{"UPDATE CustomerActivity", "UPDATE CrmAuditEvent", "UPDATE Contact", "DELETE FROM CustomerCommunication", "UPDATE CustomerFollowUp", "UPDATE Opportunity"}) {
            int i = s.indexOf(t);
            assertThat(i).as(t).isGreaterThan(-1);
            assertThat(s.substring(i, s.indexOf("executeUpdate", i))).as(t).contains(".tenantId = :t");
        }
        assertThat(s).contains("ErasureRules.confirms(").contains("ErasureRules.blocker(").doesNotContain("CustomerConsent");
    }

    @Test void endpointNeedsItsOwnPermissionAndRestoreIsRefused() throws Exception {
        String c = read("api/PopiaExportController.java");
        assertThat(c).contains("@PostMapping(\"/{id}/erase\")").contains("hasAuthority('POPIA_ERASE')").contains("erasureService.erase(");
        assertThat(read("application/internal/CustomerService.java")).contains("customer.isAnonymised()").contains("cannot be restored");
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1020__crm_erasure.sql"));
        assertThat(m).contains("anonymised_at").contains("'POPIA_ERASE'").contains("r.name = 'ADMIN'");
    }
}
