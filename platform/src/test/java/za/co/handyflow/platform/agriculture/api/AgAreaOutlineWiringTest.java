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
 * Area outlines (V1517). Reads source, so it needs no Spring context. Pins who may call each route, that every query is tenant-scoped,
 * that saving an outline never changes the typed size of the area, and that the migration adds no permission.
 */
class AgAreaOutlineWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1517__agriculture_area_outlines.sql");

    private static String read(String rel) throws IOException { return Files.readString(ROOT.resolve(rel)); }

    private static String code(String rel) throws IOException {
        return read(rel).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static final List<String> TABLE = List.of(
            "forFarm=hasAuthority('AGRICULTURE_READ')",
            "save=hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')",
            "remove=hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')",
            "boundary=hasAuthority('AGRICULTURE_READ')",
            "saveBoundary=hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')",
            "removeBoundary=hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')");

    @Test
    @DisplayName("seeing outlines needs the read right; drawing or removing one needs the right that edits a production area")
    void routePermissions() throws IOException {
        String source = read("api/AgAreaOutlineController.java");
        List<String[]> found = new ArrayList<>();
        Matcher m = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping[^\\n]*\\n((?:\\s*@[^\\n]*\\n)*?)\\s*public\\s+[^\\n]*?\\s(\\w+)\\(").matcher(source);
        while (m.find()) {
            Matcher pre = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)").matcher(m.group(2));
            found.add(new String[] {m.group(3), pre.find() ? pre.group(1) : ""});
        }
        assertEquals(TABLE.size(), found.size());
        for (String row : TABLE) {
            String method = row.substring(0, row.indexOf('='));
            String want = row.substring(row.indexOf('=') + 1);
            boolean ok = found.stream().anyMatch(f -> f[0].equals(method) && f[1].equals(want));
            assertTrue(ok, method + " should ask for " + want);
        }
        assertEquals(6, source.split("featureGuard.requireModule\\(\"agriculture\"\\)", -1).length - 1);
    }

    @Test
    @DisplayName("the three routes are the ones the farm access rules already place: a farm route and two production-area record routes")
    void paths() throws IOException {
        String c = code("api/AgAreaOutlineController.java");
        assertTrue(c.contains("\"/farms/{farmId}/area-outlines\""));
        assertEquals(2, c.split("\"/production-areas/\\{id\\}/outline\"", -1).length - 1);
        assertEquals(3, c.split("\"/farms/\\{farmId\\}/boundary\"", -1).length - 1);
    }

    @Test
    @DisplayName("every query asks for the tenant; a deleted area's outline is left out")
    void tenantScoped() throws IOException {
        String r = code("domain/repository/AgAreaOutlineRepository.java");
        int n = 0;
        Matcher q = Pattern.compile("\"(SELECT [^;]*?)\"\\)\\s*[A-Za-z<>]+ \\w+\\(", Pattern.DOTALL).matcher(r.replaceAll("\"\\s*\\+\\s*\"", ""));
        while (q.find()) { n++; assertTrue(q.group(1).contains("tenantId = :tenantId"), q.group(1)); }
        assertEquals(3, n);
        assertTrue(r.replaceAll("\"\\s*\\+\\s*\"", "").contains("WHERE o.tenantId = :tenantId AND o.farmId = :farmId AND o.areaId IN"));
        assertTrue(r.contains("a.deletedAt IS NULL"));
        assertEquals(2, r.split("a.deletedAt IS NULL", -1).length - 1);
    }

    @Test
    @DisplayName("saving looks up an active area of this tenant, never changes the area's typed size, and removing an outline does not delete the area")
    void service() throws IOException {
        String s = code("application/internal/AgAreaOutlineService.java");
        assertTrue(s.contains("areas.findActiveById(tenantId, areaId)"));
        assertFalse(s.contains(".update("));
        assertFalse(s.contains("setSizeHectares"));
        assertFalse(s.contains("areas.save"));
        assertFalse(s.contains("areas.delete"));
        assertTrue(s.contains("outlines.findByTenantAndArea(tenantId, areaId).orElse(null)"));
        assertTrue(s.contains("area.getFarmId()"));
        assertTrue(s.contains("outlines.delete(outline)"));
    }

    @Test
    @DisplayName("the migration adds one empty table, registers no permission, and allows one outline per area")
    void migration() throws IOException {
        String sql = Files.readString(MIGRATION);
        String live = sql.replaceAll("(?m)--.*$", "");
        assertTrue(live.contains("CREATE TABLE IF NOT EXISTS ag_area_outlines"));
        assertFalse(live.contains("INSERT INTO"));
        assertFalse(live.contains("permissions"));
        assertTrue(live.contains("CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_area_outlines_area ON ag_area_outlines (tenant_id, area_id)"));
        assertTrue(live.contains("CHECK (point_count BETWEEN 3 AND 200)"));
        assertTrue(live.contains("CHECK (area_hectares > 0)"));
        assertTrue(live.contains("REFERENCES ag_production_areas (id)"));
    }

    @Test
    @DisplayName("the entity's columns match the table")
    void columns() throws IOException {
        String e = code("domain/model/AgAreaOutline.java");
        String sql = Files.readString(MIGRATION).replaceAll("(?m)--.*$", "");
        Matcher m = Pattern.compile("@Column\\(name = \"(\\w+)\"").matcher(e);
        int n = 0;
        while (m.find()) { n++; assertTrue(sql.contains(m.group(1) + " "), m.group(1)); }
        assertTrue(n >= 6);
        for (String c : List.of("created_by", "created_by_name", "updated_by", "updated_by_name", "version", "points")) assertTrue(sql.contains(c + " "), c);
    }

    private static final Path BOUNDARY_MIGRATION = Path.of("src/main/resources/db/migration/V1518__agriculture_farm_boundaries.sql");

    @Test
    @DisplayName("the farm boundary service finds the farm of this tenant, never changes the farm or its typed hectares, and removing it keeps the farm")
    void boundaryService() throws IOException {
        String s = code("application/internal/AgFarmBoundaryService.java");
        assertTrue(s.contains("farms.findActiveById(tenantId, farmId)"));
        assertTrue(s.contains("references.requireActiveFarm(tenantId, farmId)"));
        assertTrue(s.contains("boundaries.findByTenantAndFarm(tenantId, farmId).orElse(null)"));
        assertTrue(s.contains("farm.getTotalHectares()"));   // the typed size is shown beside the mapped one
        assertFalse(s.contains("farms.save"));
        assertFalse(s.contains("farms.delete"));
        assertFalse(s.contains("setTotalHectares"));
        assertTrue(s.contains("boundaries.delete(boundary)"));
        assertTrue(code("domain/repository/AgFarmBoundaryRepository.java").contains("WHERE b.tenantId = :tenantId AND b.farmId = :farmId"));
    }

    @Test
    @DisplayName("the boundary migration adds one empty table, no permission, one boundary per farm, and its columns match the entity")
    void boundaryMigration() throws IOException {
        String live = Files.readString(BOUNDARY_MIGRATION).replaceAll("(?m)--.*$", "");
        assertTrue(live.contains("CREATE TABLE IF NOT EXISTS ag_farm_boundaries"));
        assertFalse(live.contains("INSERT INTO"));
        assertFalse(live.contains("permissions"));
        assertTrue(live.contains("CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_farm_boundaries_farm ON ag_farm_boundaries (tenant_id, farm_id)"));
        assertTrue(live.contains("CHECK (point_count BETWEEN 3 AND 200)"));
        assertTrue(live.contains("CHECK (area_hectares > 0)"));
        assertTrue(live.contains("REFERENCES ag_farms (id)"));
        String e = code("domain/model/AgFarmBoundary.java");
        assertTrue(e.contains("@Table(name = \"ag_farm_boundaries\")"));
        Matcher m = Pattern.compile("@Column\\(name = \"(\\w+)\"").matcher(e);
        int n = 0;
        while (m.find()) { n++; assertTrue(live.contains(m.group(1) + " "), m.group(1)); }
        assertTrue(n >= 5);
    }
}
