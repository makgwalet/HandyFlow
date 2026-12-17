package za.co.handyflow.platform.agriculture.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Agriculture P0 verification (docs/agriculture/AGRICULTURE-P0-VERIFICATION-2026-12-17.md). Reads source, so it needs no Spring context and no
 * database; run from the platform folder. Three rules that must stay true as the module grows:
 * every route asks for an AGRICULTURE permission, no change is open to a read-only user, and every repository query is tied to a tenant.
 */
class AgriculturePermissionAndTenantGuardTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");

    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");
    private static final Pattern PRE = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)");

    private record Route(String key, String http, String guard) {}

    private static List<Route> routes() throws IOException {
        List<Route> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(ROOT.resolve("api"))) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                String source = Files.readString(f);
                Matcher c = CLASS.matcher(source);
                if (!c.find()) continue;
                Matcher classRule = PRE.matcher(source.substring(0, c.start() + 1));
                String classGuard = classRule.find() ? classRule.group(1) : null;
                String body = source.substring(c.end());
                Matcher m = MAPPING.matcher(body);
                while (m.find()) {
                    Matcher sig = SIGNATURE.matcher(body);
                    if (!sig.find(m.end())) continue;
                    int start = Math.max(0, body.lastIndexOf("\n    }\n", m.start()));
                    Matcher rule = PRE.matcher(body.substring(start, sig.start()));
                    out.add(new Route(c.group(1) + "." + sig.group(1), m.group(1).toUpperCase(), rule.find() ? rule.group(1) : classGuard));
                }
            }
        }
        return out;
    }

    @Test
    @DisplayName("every Agriculture route asks for an AGRICULTURE permission")
    void everyRouteHasAnAgriculturePermission() throws IOException {
        List<Route> routes = routes();
        assertThat(routes.size()).as("routes found").isGreaterThan(150);
        List<String> bad = new ArrayList<>();
        for (Route r : routes) if (r.guard() == null || !r.guard().contains("'AGRICULTURE_")) bad.add(r.key() + " " + r.guard());
        assertThat(bad).isEmpty();
    }

    @Test
    @DisplayName("no change (POST, PUT, PATCH, DELETE) is open to someone who can only read")
    void changesNeverNeedOnlyRead() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Route r : routes()) {
            if (r.http().equals("GET")) continue;
            String g = r.guard() == null ? "" : r.guard();
            boolean writes = g.contains("AGRICULTURE_MANAGE") || g.contains("AGRICULTURE_FINANCE") || g.contains("AGRICULTURE_ADMIN");
            if (!writes) bad.add(r.key() + " " + r.http() + " " + g);
        }
        assertThat(bad).isEmpty();
    }

    @Test
    @DisplayName("every explicit repository query names the tenant, and every derived query method takes it")
    void repositoriesAreTenantScoped() throws IOException {
        List<String> bad = new ArrayList<>();
        int queries = 0;
        try (Stream<Path> files = Files.walk(ROOT.resolve("domain"))) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Repository.java")).sorted().toList()) {
                String s = Files.readString(f);
                Matcher q = Pattern.compile("@Query\\((.*?)\\)\\s*\\n\\s*([^\\n;]*);", Pattern.DOTALL).matcher(s);
                while (q.find()) {
                    queries++;
                    if (!q.group(1).toLowerCase().contains("tenant") && !q.group(2).toLowerCase().contains("tenant"))
                        bad.add(f.getFileName() + ": " + q.group(2).trim());
                }
                Matcher d = Pattern.compile("\\n\\s*(?:Optional<[^>]+>|List<[^>]+>|Page<[^>]+>|boolean|long|int)\\s+((?:find|exists|count|delete)\\w*)\\(([^)]*)\\)\\s*;").matcher(s);
                while (d.find())
                    if (!(d.group(1) + d.group(2)).toLowerCase().contains("tenant")) bad.add(f.getFileName() + ": " + d.group(1) + "(" + d.group(2) + ")");
            }
        }
        assertThat(queries).as("queries found").isGreaterThan(100);
        assertThat(bad).isEmpty();
    }
}
