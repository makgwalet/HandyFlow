package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the plan limits are asked in the right places and are off by default (the services need Spring and Postgres). */
class CatalogueEntitlementWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String BASE = "java/za/co/handyflow/platform/catalogue/application/internal/";

    @Test
    void nothingIsCheckedUnlessSwitchedOn() throws Exception {
        String s = read(BASE + "CatalogueEntitlements.java");
        assertThat(s).contains("${handyflow.catalogue.entitlements:off}");
        assertThat(s).contains("if (mode() == Mode.OFF) return;");
        assertThat(s).contains("HttpStatus.PAYMENT_REQUIRED").contains("CATALOGUE-ENTITLEMENT-REPORT");
    }

    @Test
    void theLimitsAreAskedBeforeAnythingIsSaved() throws Exception {
        String items = read(BASE + "CatalogueService.java");
        assertThat(items.indexOf("entitlements.requireSkus(tenantId, 1)")).isLessThan(items.indexOf("itemRepository.save("));
        String variants = read(BASE + "CatalogueVariantService.java");
        assertThat(variants).contains("Feature.VARIANTS").contains("requireSkus(tenantId, r.variants().size())");
        assertThat(read(BASE + "CatalogueBundleService.java")).contains("Feature.BUNDLES");
        assertThat(read(BASE + "CatalogueBulkService.java")).contains("Feature.BULK_CHANGE");
        assertThat(read(BASE + "CataloguePricingService.java")).contains("requirePriceList(tenantId, listRepository.findAllLive(tenantId).size())");
        assertThat(read(BASE + "CatalogueChannelService.java")).contains("requireChannel(tenantId, channelRepository.countForTenant(tenantId))");
    }

    @Test
    void allThreePdfsNeedTheDocumentsFeature() throws Exception {
        for (String f : new String[]{"CatalogueLabelService", "CataloguePriceSheetService", "CatalogueProductSheetService"})
            assertThat(read(BASE + f + ".java")).as(f).contains("entitlements.requireFeature(tenantId, Feature.DOCUMENTS)");
    }

    @Test
    void theTierComesFromAdminAndTheMigrationAddsTheFourTiers() throws Exception {
        assertThat(read(BASE + "CatalogueEntitlements.java")).contains("ModuleTierFacade").contains("EntitlementRules.MODULE_KEY");
        assertThat(read("java/za/co/handyflow/platform/catalogue/package-info.java")).contains("\"admin\"");
        String m = read("resources/db/migration/V1015__catalogue_module_tiers.sql");
        assertThat(m).contains("'CORE'").contains("'GROWTH'").contains("'BUSINESS'").contains("'ENTERPRISE'").contains("ON CONFLICT");
    }
}
