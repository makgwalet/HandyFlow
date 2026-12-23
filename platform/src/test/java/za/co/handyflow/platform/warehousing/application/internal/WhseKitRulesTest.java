package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kitting (0974): the rules, and that the service, ledger methods, migration and controller are wired as designed. */
class WhseKitRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID KIT = UUID.randomUUID(), A = UUID.randomUUID(), B = UUID.randomUUID(), L1 = UUID.randomUUID(), L2 = UUID.randomUUID(), LOT = UUID.randomUUID();
    private static WhseKitRules.RecipeLine rl(UUID c, String q) { return new WhseKitRules.RecipeLine(c, d(q)); }
    private static WhseKitRules.Pick pk(UUID c, UUID lot, UUID loc, String q) { return new WhseKitRules.Pick(c, lot, loc, d(q)); }
    private static final List<WhseKitRules.RecipeLine> RECIPE = List.of(rl(A, "2"), rl(B, "1.5"));

    @Test
    void recipeRules() {
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, RECIPE))).isNull();
        assertThat(msg(() -> WhseKitRules.checkRecipe(null, RECIPE)) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of())) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, null)) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of(rl(KIT, "1")))).contains("itself")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of(rl(A, "1"), rl(A, "2")))).contains("two lines")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of(rl(null, "1")))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of(rl(A, "0")))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, List.of(rl(A, "1.0001")))) != null).isTrue();
        List<WhseKitRules.RecipeLine> many = new ArrayList<>();
        for (int i = 0; i < 50; i++) many.add(rl(UUID.randomUUID(), "1"));
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, many))).isNull();
        many.add(rl(UUID.randomUUID(), "1"));
        assertThat(msg(() -> WhseKitRules.checkRecipe(KIT, many)).contains("at most 50")).isTrue();
    }

    @Test
    void kitItemMustBePlain() {
        assertThat(msg(() -> WhseKitRules.checkKitItem("K", false, false))).isNull();
        assertThat(msg(() -> WhseKitRules.checkKitItem("K", true, false)).contains("lot-tracked")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKitItem("K", false, true)).contains("serial-tracked")).isTrue();
    }

    @Test
    void kitsAreWholeNumbers() {
        assertThat(msg(() -> WhseKitRules.checkKits(d("1")))).isNull();
        assertThat(msg(() -> WhseKitRules.checkKits(d("100000")))).isNull();
        assertThat(msg(() -> WhseKitRules.checkKits(d("100001"))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKits(d("0"))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKits(d("-1"))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKits(null)) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKits(d("1.5"))).contains("whole")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkKits(d("3.0")))).isNull();
    }

    @Test
    void neededIsPerKitTimesKits() {
        assertThat(WhseKitRules.needed(RECIPE, d("4")).get(A).compareTo(d("8")) == 0).isTrue();
        assertThat(WhseKitRules.needed(RECIPE, d("4")).get(B).compareTo(d("6")) == 0).isTrue();
    }

    @Test
    void picksMustMatchTheRecipeExactly() {
        // 4 kits need 8 of A and 6 of B
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "5"), pk(A, null, L2, "3"), pk(B, LOT, L1, "6"))))).isNull();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "7"), pk(B, null, L1, "6")))).contains("short")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "9"), pk(B, null, L1, "6")))).contains("Too much")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "8")))).contains("short")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "8"), pk(B, null, L1, "6"), pk(UUID.randomUUID(), null, L1, "1")))).contains("not part")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "4"), pk(A, null, L1, "4"), pk(B, null, L1, "6")))).contains("twice")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of()) ) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), null)) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("0"), List.of(pk(A, null, L1, "1")))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, null, "8"), pk(B, null, L1, "6")))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "0"), pk(B, null, L1, "6")))) != null).isTrue();
        // a different lot at the same place is a different pick
        assertThat(msg(() -> WhseKitRules.checkPicks(RECIPE, d("4"), List.of(pk(A, null, L1, "4"), pk(A, LOT, L1, "4"), pk(B, null, L1, "6"))))).isNull();
    }

    @Test
    void oneWarehouseOnly() {
        assertThat(msg(() -> WhseKitRules.checkOneWarehouse(Set.of(UUID.randomUUID())))).isNull();
        assertThat(msg(() -> WhseKitRules.checkOneWarehouse(Set.of(UUID.randomUUID(), UUID.randomUUID()))).contains("same warehouse")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkOneWarehouse(Set.of())) != null).isTrue();
        assertThat(WhseKitRules.numberFor(12)).isEqualTo("KIT00012");
    }

    // ── wiring ────────────────────────────────────────────────────────────

    private static String method(String src, String marker) {
        int i = src.indexOf(marker);
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void buildMovesComponentsOutAndKitsIn() throws Exception {
        String svc = strip(read("application/internal/WhseKitService.java"));
        String m = method(svc, "public Build build(TenantId tenantId, UUID recipeId");
        assertThat(m.contains("FROM whse_kit_recipes WHERE id = ? AND tenant_id = ? FOR UPDATE")).isTrue();
        assertThat(m.contains("if (!(Boolean) head.get(0)[2]) throw new IllegalStateException")).isTrue();
        assertThat(m.contains("WhseKitRules.checkPicks(recipe, kits, picks)")).isTrue();
        assertThat(m.contains("WhseKitRules.checkKitItem(kit.sku(), kit.lotTracked(), kit.serialTracked())")).isTrue();
        assertThat(m.contains("WhseTransferRules.checkItem(c.sku(), c.lotTracked(), c.serialTracked(), p.lotId())")).isTrue();
        assertThat(m.contains("WhseKitRules.checkOneWarehouse(warehouses)")).isTrue();
        assertThat(m.contains("warehouses.add(warehouseOf(t, kitLocationId))")).isTrue();
        assertThat(m.contains("for (NewPick p : newPicks) warehouses.add(warehouseOf(t, p.locationId()))")).isTrue();
        assertThat(m.contains("inventory.removeForKit(tenantId, clientId, p.componentItemId(), p.locationId(), p.lotId(), p.qty()")).isTrue();
        assertThat(m.contains("inventory.addFromKit(tenantId, clientId, kitItemId, kitLocationId, kits")).isTrue();
        assertThat(m.contains("INSERT INTO whse_kit_build_lines (id, tenant_id, build_id")).isTrue();
        assertThat(m.contains("\"KIT:\" + id + \":USE:\" + n")).isTrue();
        assertThat(m.contains("\"KIT:\" + id + \":BUILD\"")).isTrue();
        assertThat(m.contains("needActor(actor)")).isTrue();
        assertThat(m.contains("UPDATE whse_kit_builds")).isFalse();
        assertThat(svc.contains("UPDATE whse_kit_builds") || svc.contains("DELETE FROM whse_kit_build")).isFalse();
        assertThat(svc.contains("AND warehouse_id")).isFalse();
        assertThat(svc.contains("SELECT warehouse_id FROM whse_locations WHERE id = ? AND tenant_id = ? AND active AND deleted_at IS NULL")).isTrue();
    }

    @Test
    void recipeSaveChecksItemsAndKeepsPastBuildsAlone() throws Exception {
        String svc = strip(read("application/internal/WhseKitService.java"));
        String m = method(svc, "public Recipe saveRecipe");
        assertThat(m.contains("WhseKitRules.checkRecipe(kitItemId, lines)")).isTrue();
        assertThat(m.contains("WhseKitRules.checkKitItem(kit.sku(), kit.lotTracked(), kit.serialTracked())")).isTrue();
        assertThat(m.contains("if (c.serialTracked()) throw new IllegalArgumentException")).isTrue();
        assertThat(m.contains("DELETE FROM whse_kit_recipe_lines")).isTrue();
        assertThat(m.contains("whse_kit_build")).isFalse();
        assertThat(m.contains("needActor(actor)")).isTrue();
        assertThat(m.contains("inventory.")).isFalse();
    }

    @Test
    void ledgerMethodsWriteKitRows() throws Exception {
        String inv = strip(read("application/internal/WhseInventoryService.java"));
        String out = inv.substring(inv.indexOf("public WhseInventory removeForKit"), inv.indexOf("public WhseInventory addFromKit"));
        assertThat(out.contains("STATUS_AVAILABLE")).isTrue();
        assertThat(out.contains("decreaseOnHandUnallocated(qty)")).isTrue();
        assertThat(out.contains("\"KIT_USE\", qty.negate()")).isTrue();
        String in = inv.substring(inv.indexOf("public WhseInventory addFromKit"));
        in = in.substring(0, in.indexOf("static String statusChangeType"));
        assertThat(in.contains("STATUS_AVAILABLE")).isTrue();
        assertThat(in.contains("increaseOnHand(qty)")).isTrue();
        assertThat(in.contains("\"KIT_BUILD\", qty,")).isTrue();
    }

    @Test
    void migrationAllowsTheTypesAndProtectsBuilds() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1491__warehousing_kitting.sql"));
        assertThat(sql.contains("'KIT_USE', 'KIT_BUILD'")).isTrue();
        assertThat(sql.contains("'COUNT_VARIANCE',")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON whse_kit_builds")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON whse_kit_build_lines")).isTrue();
        assertThat(sql.contains("CHECK (qty_per_kit > 0)")).isTrue();
        assertThat(sql.contains("CHECK (qty_used > 0)")).isTrue();
        assertThat(sql.contains("CHECK (qty_kits > 0)")).isTrue();
        assertThat(sql.contains("UNIQUE (tenant_id, client_id, kit_item_id)")).isTrue();
    }

    @Test
    void controllerRights() throws Exception {
        String c = strip(read("api/WhseKitController.java"));
        assertThat(c.contains("RECIPE = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("BUILD = \"hasAnyAuthority('WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        for (String[] p : new String[][]{{"saveRecipe(", "RECIPE"}, {"setActive(", "RECIPE"}, {"recipes(", "READ"}, {"builds(", "READ"}, {"build(@PathVariable", "READ"}, {"build(@Valid", "BUILD"}}) {
            int at = c.indexOf(" " + p[0]);
            assertThat(at > 0).isTrue();
            String before = c.substring(Math.max(0, at - 450), at);
            assertThat(before.contains("@PreAuthorize(" + p[1] + ")")).isTrue();
        }
        assertThat(c.split("featureGuard.requireModule\\(\"warehousing\"\\)", -1).length - 1).isEqualTo(6);
    }
}
