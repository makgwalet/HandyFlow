package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the product sheet is wired up and cannot carry cost (the service needs Spring and a PDF engine). */
class CatalogueProductSheetWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String SVC = "java/za/co/handyflow/platform/catalogue/application/internal/CatalogueProductSheetService.java";

    @Test
    void costAndMinimumPriceNeverReachTheSheet() throws Exception {
        String s = read(SVC);
        assertThat(s).doesNotContain("getCostPrice").doesNotContain("getMinPrice").doesNotContain("costPrice");
        String t = read("resources/documents/product-sheet.html");
        assertThat(t).doesNotContain("cost").doesNotContain("minPrice");
    }

    @Test
    void picturesGoThroughTheRulesAndTheTemplateEscapesText() throws Exception {
        assertThat(read(SVC)).contains("ProductSheetRules.imageDataUri(").contains("ProductSheetRules.attributeRows(");
        String t = read("resources/documents/product-sheet.html");
        assertThat(t).doesNotContain("th:utext=\"${doc").contains("th:text=\"${doc.name()}\"");
    }

    @Test
    void theEndpointNeedsReadAccess() throws Exception {
        String c = read("java/za/co/handyflow/platform/catalogue/api/CatalogueController.java");
        int at = c.indexOf("\"/items/{id}/sheet.pdf\"");
        assertThat(at).isGreaterThan(0);
        assertThat(c.substring(at, at + 100)).contains("@PreAuthorize(READ)");
    }
}
