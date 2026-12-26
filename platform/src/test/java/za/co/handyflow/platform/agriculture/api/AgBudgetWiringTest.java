package za.co.handyflow.platform.agriculture.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Season budgets (V1515). Reads source, so it needs no Spring context. Pins who may call each route, that approval asks for a different
 * person, that actuals are never stored, and that the migration registers the permission and grants it to nobody.
 */
class AgBudgetWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1515__agriculture_budgets.sql");

    private static String read(String rel) throws IOException { return Files.readString(ROOT.resolve(rel)); }

    private static String code(String rel) throws IOException {
        return read(rel).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static final String SEE = "hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')";
    private static final String WRITE = "hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE') and hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')";
    private static final String DELETE = "hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE')";

    private static final List<String> TABLE = List.of(
            "list=" + SEE, "get=" + SEE, "create=" + WRITE, "saveLines=" + WRITE, "approve=" + WRITE, "revise=" + WRITE, "delete=" + DELETE);

    @Test
    @DisplayName("each of the 7 routes asks for exactly the right to see (finance and invoices) or to write (the budget right as well)")
    void routePermissions() throws IOException {
        String source = read("api/AgBudgetController.java");
        List<String[]> found = new ArrayList<>();
        Matcher m = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping[^\\n]*\\n((?:\\s*@[^\\n]*\\n)*?)\\s*public\\s+[^\\n]*?\\s(\\w+)\\(").matcher(source);
        while (m.find()) {
            Matcher pre = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)").matcher(m.group(2));
            found.add(new String[] {m.group(3), pre.find() ? pre.group(1) : ""});
        }
        assertEquals(TABLE.size(), found.size());
        for (String row : TABLE) {
            String method = row.substring(0, row.indexOf('='));
            String guard = row.substring(row.indexOf('=') + 1);
            String[] hit = found.stream().filter(f -> f[0].equals(method)).findFirst().orElse(null);
            assertNotNull(hit, method);
            assertEquals(guard, hit[1], method);
        }
    }

    @Test
    @DisplayName("every route checks the agriculture module is switched on; the ones that show revenue check invoicing too")
    void moduleChecks() throws IOException {
        String c = code("api/AgBudgetController.java");
        assertEquals(1, count(c, "requireModule(\"agriculture\")"));      // in tenant(), which every route calls
        assertEquals(1, count(c, "requireModule(\"invoicing\")"));        // in tenantWithRevenue()
        assertEquals(6, count(c, "tenantWithRevenue()") - 1);
        assertTrue(c.contains("service.delete(tenant(), id)"));
    }

    private static int count(String s, String what) {
        int n = 0, i = 0;
        while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); }
        return n;
    }

    @Test
    @DisplayName("approval asks for a different person from the one who wrote the lines, and replaces an older approved budget first")
    void approvalSeparation() throws IOException {
        String s = code("application/internal/AgBudgetService.java");
        assertTrue(s.contains("separation.require(tenantId, MANAGE_PERMISSION, b.getPreparedBy(), caller.id()"));
        assertTrue(s.contains("MANAGE_PERMISSION = \"AGRICULTURE_BUDGET_MANAGE\""));
        assertTrue(s.indexOf("old.supersede()") > 0 && s.indexOf("old.supersede()") < s.indexOf("b.approve(caller.id()"));
        assertTrue(s.contains("saveAndFlush(old)"));
    }

    @Test
    @DisplayName("each change asks the rules first: only a draft is written, approved or deleted; only an approved budget is revised; a season is the farm's and has no open budget")
    void stateChecksArePinned() throws IOException {
        String s = code("application/internal/AgBudgetService.java");
        assertTrue(s.contains("AgBudgetRules.require(b.getStatus(), Action.EDIT_LINES)"));
        assertTrue(s.contains("AgBudgetRules.require(b.getStatus(), Action.APPROVE)"));
        assertTrue(s.contains("old.requireRevisable()"));
        assertTrue(s.contains("b.requireDeletable()"));
        assertTrue(s.indexOf("b.requireDeletable()") < s.indexOf("budgets.delete(b)"));
        assertTrue(s.contains("requireSeasonOfFarm(tenantId, farmId, req.seasonId())"));
        assertTrue(s.contains("filter(s -> farmId.equals(s.getFarmId()))"));
        assertTrue(s.contains("findForSeasonWithStatus(tenantId, req.seasonId(), AgBudgetRules.APPROVED).isPresent()"));
        assertTrue(s.contains("findForSeasonWithStatus(tenantId, req.seasonId(), AgBudgetRules.DRAFT).isPresent()"));
        assertTrue(s.contains("openBudget(tenantId, old, AgBudgetRules.DRAFT).isPresent()"));
        assertTrue(s.contains("findForPeriodWithStatus(tenantId, farmId, req.periodStart(), req.periodEnd(), AgBudgetRules.DRAFT).isPresent()"));
        assertTrue(s.contains("findForPeriodWithStatus(tenantId, farmId, req.periodStart(), req.periodEnd(), AgBudgetRules.APPROVED).isPresent()"));
    }

    @Test
    @DisplayName("lines are checked against the farm's active enterprises and refused when an enterprise and category repeat")
    void lineChecks() throws IOException {
        String s = code("application/internal/AgBudgetService.java");
        assertTrue(s.contains("not an active enterprise of this farm"));
        assertTrue(s.contains("only one line"));
        assertTrue(s.contains("requireLineCount"));
    }

    @Test
    @DisplayName("actuals come from the Profitability service for the budget's season and are never saved")
    void actualsAreNotStored() throws IOException {
        String s = code("application/internal/AgBudgetService.java");
        assertTrue(s.contains("profitability.farm(tenantId, b.getFarmId(), b.getSeasonId())"));
        assertFalse(code("domain/model/AgBudgetLine.java").contains("actual"));
        assertFalse(code("domain/model/AgBudget.java").toLowerCase().contains("actual"));
        assertFalse(Files.readString(MIGRATION).replaceAll("(?m)--.*$", "").toLowerCase().contains("actual"));
    }

    @Test
    @DisplayName("every query names the tenant, none asks IS NULL of a parameter, and a budget line has no setters")
    void repositories() throws IOException {
        for (String f : List.of("domain/repository/AgBudgetRepository.java", "domain/repository/AgBudgetLineRepository.java")) {
            String s = code(f);
            Matcher q = Pattern.compile("@Query\\(\"([^\"]*)\"").matcher(s);
            int n = 0;
            while (q.find()) { n++; assertTrue(q.group(1).contains("tenantId = :tenantId"), q.group(1)); assertFalse(q.group(1).contains("IS NULL"), q.group(1)); }
            assertTrue(n >= 2, f);
        }
        assertFalse(Pattern.compile("\\bvoid\\s+set[A-Z]").matcher(code("domain/model/AgBudgetLine.java")).find());
    }

    @Test
    @DisplayName("the migration registers the permission, grants it to nobody, and its category list is the rules' list")
    void migration() throws IOException {
        String sql = Files.readString(MIGRATION).replaceAll("(?m)--.*$", "");
        assertTrue(sql.contains("'AGRICULTURE_BUDGET_MANAGE'"));
        assertFalse(sql.contains("role_permissions"));
        assertFalse(sql.contains("token_version"));
        assertTrue(sql.contains("ON CONFLICT (name) DO NOTHING"));
        Matcher m = Pattern.compile("category\\s+VARCHAR\\(20\\)\\s+NOT NULL CHECK \\(category IN \\(([^)]*)\\)\\)").matcher(sql);
        assertTrue(m.find());
        String rules = code("domain/rules/AgBudgetRules.java");
        for (String c : m.group(1).replace("'", "").split(",")) assertTrue(rules.contains("String " + c.trim() + " = \"" + c.trim() + "\""), c);
        assertEquals(6, m.group(1).split(",").length);
        for (String st : List.of("DRAFT", "APPROVED", "SUPERSEDED")) assertTrue(sql.contains("'" + st + "'"), st);
        assertTrue(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_one_draft ON ag_budgets (tenant_id, season_id) WHERE status = 'DRAFT'"));
        assertTrue(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_one_approved ON ag_budgets (tenant_id, season_id) WHERE status = 'APPROVED'"));
        assertTrue(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budget_lines_one"));
    }

    @Test
    @DisplayName("budget URLs are placed by the farm access rules and the resolver, and a template carries the right")
    void farmAccessAndTemplate() throws IOException {
        assertTrue(code("domain/rules/AgFarmRouteRules.java").contains("Map.entry(\"budgets\", RecordType.BUDGET)"));
        assertTrue(code("application/internal/AgFarmResolver.java").contains("Map.entry(RecordType.BUDGET, \"ag_budgets\")"));
        String t = code("application/internal/AgricultureRoleTemplates.java");
        int at = t.indexOf("\"BUDGET_PLANNER\"");
        assertTrue(at > 0);
        String block = t.substring(at, t.indexOf(");", at));
        assertTrue(block.contains("AGRICULTURE_BUDGET_MANAGE") && block.contains("AGRICULTURE_FINANCE") && block.contains("AGRICULTURE_READ"));
        assertFalse(block.contains("AGRICULTURE_ADMIN"));
    }
}
