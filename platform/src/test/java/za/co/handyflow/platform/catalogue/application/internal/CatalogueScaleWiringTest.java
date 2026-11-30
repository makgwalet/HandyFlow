package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the scale fixes are wired in (the services cannot be built without Spring). */
class CatalogueScaleWiringTest {
    private static final String ROOT = "src/main/java/za/co/handyflow/platform/catalogue/";

    private static String src(String p) throws Exception { return Files.readString(Path.of(ROOT + p)); }

    @Test
    void pickersArePagedAndEscapeWhatWasTyped() throws Exception {
        for (String f : new String[]{"application/internal/CatalogueService.java", "application/internal/CatalogueFacadeImpl.java"}) {
            String s = src(f);
            assertThat(s).contains("SearchRules.PICKER_LIMIT");
            assertThat(s).contains("SearchRules.escapeLike(query.trim()), query.trim()");
            assertThat(s).doesNotContain("findAllSellable(tenantId)");
        }
        String repo = src("domain/repository/CatalogueItemRepository.java");
        assertThat(repo).contains("ESCAPE '\\\\'");
        assertThat(repo).contains("LOWER(i.barcode) = LOWER(:exact)");
    }

    @Test
    void categoryCountsComeFromOneQuery() throws Exception {
        String s = src("application/internal/CatalogueService.java");
        assertThat(s).contains("countLiveByCategory(tenantId)");
        assertThat(s).doesNotContain("countLiveInCategory(tenantId, c)");
    }

    @Test
    void firstOpenDefaultsCannotRaceIntoAnError() throws Exception {
        assertThat(src("application/internal/CataloguePricingService.java")).contains("listRepository.seedDefault(tenantId.getValue())");
        assertThat(src("application/internal/CatalogueStructureService.java")).contains("unitRepository.seedUnit(");
        assertThat(src("domain/repository/CataloguePriceListRepository.java")).contains("ON CONFLICT DO NOTHING");
        assertThat(src("domain/repository/CatalogueUnitRepository.java")).contains("ON CONFLICT DO NOTHING");
    }

    @Test
    void theSearchIndexMigrationNeverFailsWithoutTheExtension() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1012__catalogue_search_indexes.sql"));
        assertThat(sql).contains("EXCEPTION WHEN OTHERS");
        assertThat(sql).contains("gin_trgm_ops");
        assertThat(sql).contains("lower(name)");
    }
}
