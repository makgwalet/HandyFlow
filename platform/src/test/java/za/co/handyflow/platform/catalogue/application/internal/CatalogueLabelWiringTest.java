package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the labels are wired up and cannot carry cost (the service needs Spring, ZXing and a PDF engine). */
class CatalogueLabelWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String SVC = "java/za/co/handyflow/platform/catalogue/application/internal/CatalogueLabelService.java";

    @Test
    void costNeverReachesALabel() throws Exception {
        assertThat(read(SVC)).doesNotContain("getCostPrice").doesNotContain("costPrice");
        assertThat(read("resources/documents/labels.html")).doesNotContain("cost");
    }

    @Test
    void layoutAndLimitsComeFromTheRulesAndTheEndpointIsAnExport() throws Exception {
        String s = read(SVC);
        assertThat(s).contains("LabelRules.layout(wants, preset, start)").contains("LabelRules.copies(it.copies())").contains("LabelRules.codeFor(");
        String c = read("java/za/co/handyflow/platform/catalogue/api/CatalogueController.java");
        int at = c.indexOf("\"/labels.pdf\"");
        assertThat(at).isGreaterThan(0);
        assertThat(c.substring(at, at + 120)).contains("@PreAuthorize(EXPORT)");
    }

    @Test
    void theTemplateEscapesTextAndOnlyNumbersGoIntoStyles() throws Exception {
        String t = read("resources/documents/labels.html");
        assertThat(t).doesNotContain("th:utext").contains("th:text=\"${c.name()}\"");
        String s = read(SVC);
        assertThat(s).contains("String.format(Locale.ROOT, \"left:%.2fmm;top:%.2fmm;width:%.2fmm;height:%.2fmm;\"");
    }
}
