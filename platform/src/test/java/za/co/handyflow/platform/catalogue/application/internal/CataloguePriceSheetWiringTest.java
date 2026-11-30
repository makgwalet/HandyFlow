package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the price list PDF is wired up and cannot carry cost (the service needs Spring and a PDF engine). */
class CataloguePriceSheetWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String SVC = "java/za/co/handyflow/platform/catalogue/application/internal/CataloguePriceSheetService.java";

    @Test
    void costNeverReachesThePriceList() throws Exception {
        assertThat(read(SVC)).doesNotContain("getCostPrice").doesNotContain("costPrice");
        assertThat(read("resources/documents/price-list.html")).doesNotContain("cost");
    }

    @Test
    void onlyActivePricedItemsAreListedAndVatNeedsRegistration() throws Exception {
        String s = read(SVC);
        assertThat(s).contains("CatalogueItemStatus.ACTIVE").contains("if (price == null) continue;");
        assertThat(s).contains("boolean inclusive = vatInclusive && registered;");
    }

    @Test
    void theEndpointIsAnExportAndTheTemplateEscapesText() throws Exception {
        String c = read("java/za/co/handyflow/platform/catalogue/api/CatalogueController.java");
        int at = c.indexOf("\"/price-list.pdf\"");
        assertThat(at).isGreaterThan(0);
        assertThat(c.substring(at, at + 120)).contains("@PreAuthorize(EXPORT)");
        String t = read("resources/documents/price-list.html");
        assertThat(t).doesNotContain("th:utext=\"${doc").contains("th:text=\"${l.name()}\"");
        assertThat(read("java/za/co/handyflow/platform/catalogue/package-info.java")).contains("\"identity\"");
    }
}
