package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check new tenants get their catalogue defaults and that first use still works (the services need Spring and Postgres). */
class CatalogueSeedWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/catalogue/" + p)); }

    @Test
    void aNewTenantGetsUnitsAndTheRetailList() throws Exception {
        String s = read("application/internal/CatalogueTenantEvents.java");
        assertThat(s).contains("@ApplicationModuleListener").contains("TenantCreatedEvent")
                .contains("structure.seedStandardUnits(event.tenantId())").contains("pricing.defaultListId(event.tenantId())");
    }

    @Test
    void aFailureAtSignUpIsLoggedNotThrown() throws Exception {
        assertThat(read("application/internal/CatalogueTenantEvents.java")).contains("catch (RuntimeException e)").contains("log.warn(");
    }

    @Test
    void firstOpenStillCreatesUnitsThroughTheSameMethod() throws Exception {
        String s = read("application/internal/CatalogueStructureService.java");
        assertThat(s).contains("public void seedStandardUnits(TenantId tenantId)");
        assertThat(s.indexOf("seedStandardUnits(tenantId);")).isLessThan(s.indexOf("findAllLive(tenantId).stream()"));
    }
}
