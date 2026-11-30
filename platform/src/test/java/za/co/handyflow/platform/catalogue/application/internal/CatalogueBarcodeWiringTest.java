package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check extra barcodes are found at the till and cannot clash (the services need Spring and Postgres). */
class CatalogueBarcodeWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String BASE = "java/za/co/handyflow/platform/catalogue/";

    @Test
    void theTillAndTheDuplicateCheckLookAtExtraBarcodesToo() throws Exception {
        String repo = read(BASE + "domain/repository/CatalogueItemRepository.java");
        int scan = repo.indexOf("findSellableByBarcode");
        assertThat(repo.substring(repo.lastIndexOf("@Query", scan), scan)).contains("CatalogueItemBarcode");
        int taken = repo.indexOf("boolean barcodeTaken");
        assertThat(repo.substring(repo.lastIndexOf("@Query", taken), taken)).contains("CatalogueItemBarcode");
    }

    @Test
    void addingChecksTheRulesThenEveryClash() throws Exception {
        String s = read(BASE + "application/internal/CatalogueBarcodeService.java");
        assertThat(s).contains("BarcodeRules.clean(r.barcode())").contains("itemRepository.barcodeTaken(tenantId, code, itemId)").contains("BarcodeRules.MAX_EXTRA");
        assertThat(s.indexOf("BarcodeRules.clean")).isLessThan(s.indexOf("barcodeRepository.save"));
    }

    @Test
    void theMigrationDoesNotLetADeletedItemBlockACode() throws Exception {
        String m = read("resources/db/migration/V1013__catalogue_item_barcodes.sql");
        assertThat(m).doesNotContain("UNIQUE INDEX").contains("ON DELETE CASCADE");
    }
}
