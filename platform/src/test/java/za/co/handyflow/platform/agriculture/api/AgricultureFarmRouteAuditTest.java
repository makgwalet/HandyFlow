package za.co.handyflow.platform.agriculture.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Farm access audit (docs/agriculture/AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md). Reads source, so it needs no Spring context.
 * It pins how every Agriculture route names the farm it touches, so that when farm access is enforced no route can be added that
 * the check does not know how to resolve: A = a farmId in the path, B = /farms/{id}, C = the id of a record that belongs to a farm,
 * D = no id at all (lists, creates, tenant-wide catalogues, cross-farm summaries).
 */
class AgricultureFarmRouteAuditTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture/api");
    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern BASE = Pattern.compile("@RequestMapping\\(\"([^\"]*)\"\\)");
    private static final Pattern MAPPING = Pattern.compile("@(?:Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");

    /** Controller.method of the routes that name no farm and no farm-owned record. Each needs a decision when access is enforced. */
    private static final List<String> NO_ID_ROUTES = List.of(
            "AgCropTypeController.addStandardCropTypes",
            "AgCropTypeController.createCropType",
            "AgCropTypeController.getCropTypes",
            "AgDashboardController.getDashboard",
            "AgEquipmentFuelController.equipment",
            "AgFarmAccessController.getAccess",
            "AgJobCardController.list",
            "AgFarmAccessController.setAccess",
            "AgFarmController.createFarm",
            "AgricultureRoleTemplateController.list",
            "AgFarmController.getFarms",
            "AgLabourController.getSettings",
            "AgLabourController.updateSettings",
            "AgProfitabilityController.overview",
            "AgSpeciesController.addStandardSpecies",
            "AgSpeciesController.createSpecies",
            "AgSpeciesController.getSpecies",
            "AgSupplierController.suppliers",
            "AgTrendsController.getTrends");

    private static Map<String, String> routes() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(ROOT)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                String source = Files.readString(f);
                Matcher c = CLASS.matcher(source);
                Matcher b = BASE.matcher(source);
                if (!c.find()) continue;
                String base = b.find() && b.start() < c.start() ? b.group(1) : "";
                String body = source.substring(c.end());
                Matcher m = MAPPING.matcher(body);
                while (m.find()) {
                    Matcher sig = SIGNATURE.matcher(body);
                    if (!sig.find(m.end())) continue;
                    String sub = "";
                    if (m.group(1) != null) { Matcher q = QUOTED.matcher(m.group(1)); if (q.find()) sub = q.group(1); }
                    out.put(c.group(1) + "." + sig.group(1), (base + sub).replace("/api/v1/agriculture", ""));
                }
            }
        }
        return out;
    }

    private static String kind(String path) {
        if (path.matches(".*/farms/\\{farmId\\}.*")) return "A";
        if (path.matches("/farms/\\{id\\}.*")) return "B";
        if (path.matches(".*\\{(?!farmId\\})\\w+\\}.*")) return "C";
        return "D";
    }

    @Test
    @DisplayName("227 routes: 47 with a farmId, 8 on /farms/{id}, 153 with a farm-owned record id, 19 with no id")
    void everyRouteIsClassified() throws IOException {
        Map<String, Long> n = new TreeMap<>();
        routes().values().forEach(p -> n.merge(kind(p), 1L, Long::sum));
        assertThat(routes()).hasSize(227);
        assertThat(n).containsEntry("A", 47L).containsEntry("B", 8L).containsEntry("C", 153L).containsEntry("D", 19L);
    }

    @Test
    @DisplayName("the routes with no id are exactly the ones the audit lists")
    void noIdRoutesAreTheListedOnes() throws IOException {
        List<String> found = new ArrayList<>();
        routes().forEach((k, p) -> { if (kind(p).equals("D")) found.add(k); });
        assertThat(found).containsAll(NO_ID_ROUTES);
        assertThat(NO_ID_ROUTES).containsAll(found);
        assertThat(found).hasSize(19);
    }
}
