package za.co.handyflow.platform.agriculture.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.Kind;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.RecordType;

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
 * Farm access coverage. Reads source, so it needs no Spring context. Every Agriculture route must be one the farm access check can
 * place (AgFarmRouteRules), and the resolver must know how to find the farm of every kind of record. A new route that fails here would
 * otherwise be refused for restricted users, or worse, be added without anyone deciding how it is checked.
 */
class AgricultureFarmRouteCoverageTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern BASE = Pattern.compile("@RequestMapping\\(\"([^\"]*)\"\\)");
    private static final Pattern MAPPING = Pattern.compile("@(?:Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");
    private static final String SAMPLE = "33333333-3333-3333-3333-333333333333";

    private static Map<String, String> routes() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(ROOT.resolve("api"))) {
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
                    out.put(c.group(1) + "." + sig.group(1), base + sub);
                }
            }
        }
        return out;
    }

    private static String concrete(String path) {
        return path.replace("{type}", "animals").replaceAll("\\{\\w+\\}", SAMPLE);
    }

    @Test
    @DisplayName("every one of the 214 routes is placed by the farm access rules")
    void everyRouteIsPlaced() throws IOException {
        List<String> unplaced = new ArrayList<>();
        Map<String, Long> kinds = new TreeMap<>();
        for (Map.Entry<String, String> r : routes().entrySet()) {
            Kind k = AgFarmRouteRules.parse(concrete(r.getValue()), SAMPLE).kind();
            kinds.merge(k.name(), 1L, Long::sum);
            if (k == Kind.UNKNOWN) unplaced.add(r.getKey() + " " + r.getValue());
        }
        assertThat(routes()).hasSize(214);
        assertThat(unplaced).isEmpty();
        // 41 + 8 farm routes, 2 collection routes (list, create), 4 summaries (the job card list is one), the catalogues and settings, the rest are records
        assertThat(kinds).containsEntry("FARM", 49L).containsEntry("COLLECTION", 2L).containsEntry("SUMMARY", 4L);
    }

    @Test
    @DisplayName("the resolver has a query for every kind of record")
    void resolverCoversEveryRecordType() throws IOException {
        String source = Files.readString(ROOT.resolve("application/internal/AgFarmResolver.java"));
        List<String> missing = new ArrayList<>();
        for (RecordType t : RecordType.values()) if (!source.contains("RecordType." + t.name())) missing.add(t.name());
        assertThat(missing).isEmpty();
    }

    @Test
    @DisplayName("every resolver query is tenant-scoped")
    void resolverQueriesNameTheTenant() throws IOException {
        String source = Files.readString(ROOT.resolve("application/internal/AgFarmResolver.java"));
        int from = 0;
        int checked = 0;
        List<String> bad = new ArrayList<>();
        while ((from = source.indexOf("\"SELECT ", from)) >= 0) {
            int end = source.indexOf(");", from);
            String statement = source.substring(from, end);
            if (!statement.contains("tenant_id = ?")) bad.add(statement);
            checked++;
            from = end;
        }
        assertThat(checked).isGreaterThan(4);
        assertThat(bad).isEmpty();
    }

    @Test
    @DisplayName("the three cross-farm summaries read the user's farm scope, and the guard no longer refuses them")
    void summariesAreFilteredByScope() throws IOException {
        for (String service : List.of("AgDashboardService", "AgTrendsService", "AgProfitabilityService")) {
            String source = Files.readString(ROOT.resolve("application/internal/" + service + ".java"));
            assertThat(source).as(service).contains("farmAccess.currentScope()");
            assertThat(source).as(service).contains("AgFarmAccessRules.");
        }
        String guard = Files.readString(ROOT.resolve("application/internal/AgFarmAccessGuard.java"));
        assertThat(guard).doesNotContain("AG_FARM_ACCESS_SUMMARY");
    }
}
