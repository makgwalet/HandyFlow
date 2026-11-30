package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check pack sizes use their rules and are offered to other modules (the services need Spring and Postgres). */
class CataloguePackWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String BASE = "java/za/co/handyflow/platform/catalogue/";

    @Test
    void addingChecksTheRulesAndThePricePermissionBeforeSaving() throws Exception {
        String s = read(BASE + "application/internal/CataloguePackService.java");
        assertThat(s).contains("PackRules.name(r.name())").contains("PackRules.quantity(r.quantity())").contains("PackRules.MAX_PACKS");
        assertThat(s.indexOf("caller.canWritePrices()")).isLessThan(s.indexOf("packRepository.save"));
    }

    @Test
    void otherModulesCanReadPacksThroughTheFacade() throws Exception {
        assertThat(read(BASE + "CatalogueFacade.java")).contains("default java.util.List<PackInfo> packsOf(");
        assertThat(read(BASE + "application/internal/CatalogueFacadeImpl.java")).contains("PackRules.packPrice(");
    }

    @Test
    void theMigrationRefusesBadQuantitiesAndDuplicateNames() throws Exception {
        String m = read("resources/db/migration/V1014__catalogue_item_packs.sql");
        assertThat(m).contains("CHECK (quantity > 0)").contains("uq_catalogue_item_packs_name").contains("ON DELETE CASCADE");
    }
}
