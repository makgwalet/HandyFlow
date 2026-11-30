package za.co.handyflow.platform.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The sidebar shows a section to anyone holding one of its permissions, so the API behind it must admit every one of them,
 * otherwise the person sees a section that answers "forbidden". Reads both sources, as the controller cannot be built here.
 */
class CataloguePermissionParityTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of(p)); }

    private static final String CONTROLLER = "src/main/java/za/co/handyflow/platform/catalogue/api/CatalogueController.java";
    private static final String SECTIONS = "../handyflow-web/src/navigation/moduleSections.ts";

    /** The permissions a controller constant admits, with the shared role list expanded. */
    private static String constant(String name) throws Exception {
        String src = read(CONTROLLER);
        Matcher m = Pattern.compile("private static final String " + name + " =([^;]*);", Pattern.DOTALL).matcher(src);
        assertThat(m.find()).as("constant " + name).isTrue();
        String body = m.group(1);
        if (body.contains("CataloguePermissions.ANY_CATALOGUE_ROLE")) {
            Matcher r = Pattern.compile("ANY_CATALOGUE_ROLE =([^;]*);", Pattern.DOTALL)
                    .matcher(read("src/main/java/za/co/handyflow/platform/catalogue/api/CataloguePermissions.java"));
            assertThat(r.find()).isTrue();
            body += r.group(1);
        }
        return body;
    }

    private static List<String> sidebar(String id) throws Exception {
        String src = read(SECTIONS);
        int from = src.indexOf("export const CATALOGUE_SECTIONS");
        assertThat(from).isGreaterThan(0);
        Matcher m = Pattern.compile("\\{ id: '" + id + "'[^\\n]*?anyPermission: \\[([^\\]]*)\\]").matcher(src.substring(from));
        assertThat(m.find()).as("sidebar section " + id).isTrue();
        List<String> out = new ArrayList<>();
        Matcher p = Pattern.compile("'([A-Z_]+)'").matcher(m.group(1));
        while (p.find()) out.add(p.group(1));
        return out;
    }

    private static void admits(String section, String constantName) throws Exception {
        String api = constant(constantName);
        for (String permission : sidebar(section)) {
            assertThat(api).as(section + " is shown to " + permission + " but " + constantName + " refuses it").contains("'" + permission + "'");
        }
    }

    @Test
    void everySidebarSectionIsOpenToWhoeverCanSeeIt() throws Exception {
        admits("approvals", "APPROVAL_VIEW");
        admits("pricelists", "READ");
        admits("priceapprovals", "PRICE_QUEUE");
        admits("channels", "READ");
        admits("quality", "READ");
        admits("suggestions", "WRITE");
        admits("reports", "READ");
        admits("units", "PICK");
        admits("attributes", "READ");
    }

    @Test
    void importAndExportSectionIsOpenToEitherRole() throws Exception {
        String src = read(CONTROLLER);
        assertThat(src).contains("@GetMapping(value = \"/import/template\"");
        assertThat(src).contains("hasAnyAuthority('CATALOGUE_IMPORT','CATALOGUE_EXPORT','SETTINGS_MANAGE')");
    }

    @Test
    void costAndFloorPriceGoOnlyThroughThePriceQueueRoles() throws Exception {
        String src = read(CONTROLLER);
        int pricing = src.indexOf("\"/items/{id}/pricing\"");
        assertThat(src.substring(pricing, pricing + 160)).contains("PRICE_QUEUE");
        assertThat(src).doesNotContain("PRICE_READ =");
        String svc = read("src/main/java/za/co/handyflow/platform/catalogue/application/internal/CataloguePricingService.java");
        assertThat(svc).contains("caller.canSeePrices() ? item.getCostPrice() : null");
    }

    @Test
    void exportsAreLoggedInTheAuditTrail() throws Exception {
        String svc = read("src/main/java/za/co/handyflow/platform/catalogue/application/internal/CatalogueImportService.java");
        assertThat(svc).contains("CatalogueAuditAction.EXPORTED");
        assertThat(svc.indexOf("recordExport(tenantId, caller")).isLessThan(svc.indexOf("for (Existing e : ctx.existing())", svc.indexOf("public String export")));
    }
}
