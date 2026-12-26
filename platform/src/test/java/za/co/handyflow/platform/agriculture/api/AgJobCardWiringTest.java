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
 * Job cards (V1514). Reads source, so it needs no Spring context. Pins who may call each route, that photos are scoped to the card,
 * that approval asks for a different person, and that the migration registers the two permissions and grants them to nobody.
 */
class AgJobCardWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1514__agriculture_job_cards.sql");

    private static String read(String rel) throws IOException { return Files.readString(ROOT.resolve(rel)); }

    /** Source without comments, so a word in a comment cannot satisfy or break a check. */
    private static String code(String rel) throws IOException {
        return read(rel).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static final String RW = "hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')";
    private static final String BOTH = "hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')";
    private static final String MGR = "hasAuthority('AGRICULTURE_TASK_MANAGE')";

    /** method=guard. */
    private static final List<String> TABLE = List.of(
            "listForFarm=" + RW, "list=" + RW, "get=" + RW,
            "create=" + MGR, "update=" + MGR, "assign=" + MGR, "approve=" + MGR, "sendBack=" + MGR, "cancel=" + MGR, "addItem=" + MGR,
            "start=" + BOTH, "submit=" + BOTH, "tick=" + BOTH, "addTime=" + BOTH, "removeTime=" + BOTH, "attachEvidence=" + BOTH,
            "listEvidence=" + RW, "downloadEvidence=" + RW);

    private static List<String[]> routes(String source) {
        List<String[]> out = new ArrayList<>();
        Matcher m = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping[^\\n]*\\n((?:\\s*@[^\\n]*\\n)*?)\\s*public\\s+[^\\n]*?\\s(\\w+)\\(").matcher(source);
        while (m.find()) {
            Matcher pre = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)").matcher(m.group(2));
            out.add(new String[] {m.group(3), pre.find() ? pre.group(1) : "", m.group(1)});
        }
        return out;
    }

    @Test
    @DisplayName("each of the 18 routes asks for exactly the right to see, work or manage")
    void routePermissions() throws IOException {
        List<String[]> found = routes(read("api/AgJobCardController.java"));
        assertEquals(TABLE.size(), found.size());
        for (String row : TABLE) {
            String method = row.substring(0, row.indexOf('='));
            String guard = row.substring(row.indexOf('=') + 1);
            String[] r = found.stream().filter(f -> f[0].equals(method)).findFirst().orElse(null);
            assertNotNull(r, method + " is missing");
            assertEquals(guard, r[1], method);
        }
    }

    @Test
    @DisplayName("what changes a card needs a supervisor, except the worker's own steps; nothing is deleted but an hours line")
    void changesAreNotOpenToReaders() throws IOException {
        int deletes = 0;
        for (String[] r : routes(read("api/AgJobCardController.java"))) {
            if (r[2].equals("Delete")) deletes++;
            if (!r[2].equals("Get")) assertFalse(r[1].contains("AGRICULTURE_READ"), r[0] + " must not need only AGRICULTURE_READ");
        }
        assertEquals(1, deletes);
        assertTrue(read("api/AgJobCardController.java").contains("@DeleteMapping(\"/job-cards/{id}/time/{timeId}\")"));
    }

    @Test
    @DisplayName("every route checks the module is bought, through tenant(); the photo routes use the scoped calls and check the card")
    void controllerWiring() throws IOException {
        String c = code("api/AgJobCardController.java");
        assertTrue(c.contains("featureGuard.requireModule(SOURCE_MODULE)"));
        assertEquals(TABLE.size(), c.split("tenant\\(\\)", -1).length - 1 - 1, "tenant() is called once per route (plus its definition)");
        assertTrue(c.contains("evidenceFacade.downloadScoped("));
        assertFalse(c.contains("evidenceFacade.download("));
        assertFalse(c.contains("evidenceFacade.detach"));
        assertTrue(c.contains("service.requireMayAddPhoto(tenantId, caller(), id);"));
        assertTrue(c.contains("service.requireMayViewPhotos(tenantId, caller(), id);"));
        assertTrue(c.contains("service.requireMayViewPhotos(tenantId, caller(), service.cardOfEvidence(tenantId, evidenceId));"));
        assertTrue(c.contains("AGRICULTURE_TASK_MANAGE"));
        assertFalse(c.contains("AGRICULTURE_ADMIN"));
    }

    @Test
    @DisplayName("the service: approval asks for a different person, a worker cannot reach another worker's card, links must be on the card's farm")
    void serviceWiring() throws IOException {
        String s = code("application/internal/AgJobCardService.java");
        assertTrue(s.contains("separation.require(tenantId, APPROVE_PERMISSION, card.getAssignedTo(), caller.id(),"));
        assertTrue(s.contains("static final String APPROVE_PERMISSION = \"AGRICULTURE_TASK_MANAGE\";"));
        assertTrue(s.contains("AgJobCardRules.mayView(caller.manager(), caller.id(), card.getAssignedTo())"));
        assertTrue(s.contains("AgJobCardRules.mayWork(caller.manager(), caller.id(), card.getAssignedTo())"));
        assertTrue(s.contains("AgReferenceRules.requireOnFarm(\"group \" + g.getBatchNumber(), g.getFarmId(), farmId);"));
        assertTrue(s.contains("AgReferenceRules.requireOnFarm(\"crop cycle\", c.getFarmId(), farmId);"));
        assertTrue(s.contains("references.checkPlacement(tenantId, farmId, areaId, null);"));
        assertTrue(s.contains("references.requireActiveFarm(tenantId, farmId);"));
        assertTrue(s.contains("AgFarmAccessRules.canUse(farmAccess.scopeOf(userId), farmId)"));
        assertTrue(s.contains("if (farmId != null && !AgFarmAccessRules.canUse(scope, farmId)) throw new ResourceNotFoundException(\"Farm\""));
        assertTrue(s.contains("status = 'ACTIVE'"));
        // every query by a person's id also names the tenant
        for (String q : List.of("FROM users WHERE tenant_id = ?", "FROM evidence WHERE tenant_id = ?")) assertTrue(s.contains(q), q);
    }

    @Test
    @DisplayName("the list query never takes a null (Postgres cannot type it) and every repository query names the tenant")
    void repositories() throws IOException {
        for (String f : List.of("AgJobCardRepository", "AgJobCardItemRepository", "AgJobCardTimeRepository")) {
            String s = code("domain/repository/" + f + ".java");
            assertFalse(s.toUpperCase().contains("IS NULL"), f + " must not test a parameter for null");
            Matcher q = Pattern.compile("@Query\\((.*?)\\)\\s*\\n", Pattern.DOTALL).matcher(s);
            int n = 0;
            while (q.find()) { n++; assertTrue(q.group(1).contains("tenantId = :tenantId"), f + " query without the tenant: " + q.group(1)); }
            assertTrue(n >= 1, f);
        }
        assertTrue(code("domain/repository/AgJobCardRepository.java").contains("(:status = '' OR c.status = :status)"));
    }

    @Test
    @DisplayName("hours lines have no setters, so a line can be removed but never edited in place")
    void timeIsNotEdited() throws IOException {
        assertFalse(code("domain/model/AgJobCardTime.java").contains("public void set"));
        assertFalse(code("domain/model/AgJobCardTime.java").contains("public void update"));
        assertFalse(code("domain/model/AgJobCardItem.java").contains("public void update"));
    }

    @Test
    @DisplayName("the migration registers the two permissions, grants them to no role, and every table names the tenant")
    void migration() throws IOException {
        String sql = Files.readString(MIGRATION).replaceAll("(?m)^--.*$", "");
        assertTrue(sql.contains("'AGRICULTURE_TASK_EXECUTE'"));
        assertTrue(sql.contains("'AGRICULTURE_TASK_MANAGE'"));
        assertFalse(sql.toLowerCase().contains("role_permissions"), "granting is the owner's decision, not the migration's");
        assertFalse(sql.toLowerCase().contains("token_version"));
        assertFalse(sql.toLowerCase().contains("delete from"));
        assertFalse(sql.toLowerCase().contains("drop "));
        for (String t : List.of("ag_job_cards", "ag_job_card_items", "ag_job_card_time")) {
            int at = sql.indexOf("CREATE TABLE IF NOT EXISTS " + t + " (");
            assertTrue(at >= 0, t);
            String body = sql.substring(at, sql.indexOf(");", at));
            assertTrue(body.contains("tenant_id"), t);
        }
        assertTrue(sql.contains("ck_ag_job_cards_status"));
        assertTrue(sql.contains("CHECK (hours > 0 AND hours <= 24)"));
        for (String s : List.of("'OPEN'", "'ASSIGNED'", "'IN_PROGRESS'", "'SUBMITTED'", "'APPROVED'", "'CANCELLED'")) assertTrue(sql.contains(s), s);
    }

    @Test
    @DisplayName("the migration's status list is exactly the rules' status list")
    void statusesMatch() throws IOException {
        String sql = Files.readString(MIGRATION);
        Matcher m = Pattern.compile("status IN \\(([^)]*)\\)").matcher(sql);
        assertTrue(m.find());
        List<String> inSql = new ArrayList<>();
        for (String p : m.group(1).split(",")) inSql.add(p.trim().replace("'", ""));
        assertEquals(new java.util.TreeSet<>(za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules.STATUSES), new java.util.TreeSet<>(inSql));
        Matcher t = Pattern.compile("task_type IN \\(([^)]*)\\)").matcher(sql);
        assertTrue(t.find());
        List<String> types = new ArrayList<>();
        for (String p : t.group(1).split(",")) types.add(p.trim().replace("'", ""));
        assertEquals(new java.util.TreeSet<>(za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules.TASK_TYPES), new java.util.TreeSet<>(types));
    }

    @Test
    @DisplayName("the resolver finds a job card's farm and its photos' farm")
    void resolver() throws IOException {
        String r = read("application/internal/AgFarmResolver.java");
        assertTrue(r.contains("RecordType.JOB_CARD, \"ag_job_cards\""));
        assertTrue(r.contains("LEFT JOIN ag_job_cards j ON e.related_entity_type = 'AgJobCard'"));
        assertTrue(r.contains("COALESCE(a.farm_id, g.farm_id, c.farm_id, j.farm_id)"));
    }

    @Test
    @DisplayName("the worker and supervisor role templates carry only the job card rights, and the worker cannot manage")
    void templates() throws IOException {
        var worker = za.co.handyflow.platform.agriculture.application.internal.AgricultureRoleTemplates.all().get("JOB_WORKER").permissions();
        var boss = za.co.handyflow.platform.agriculture.application.internal.AgricultureRoleTemplates.all().get("JOB_SUPERVISOR").permissions();
        assertEquals(java.util.Set.of("AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"), worker);
        assertEquals(java.util.Set.of("AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE", "AGRICULTURE_TASK_EXECUTE"), boss);
    }
}
