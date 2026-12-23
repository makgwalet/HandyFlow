package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Un-kitting (0976): the rules, and that the service, ledger methods, migration and controller are wired as designed. */
class WhseUnkitRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), LOT = UUID.randomUUID(), L1 = UUID.randomUUID();

    @Test
    void kitsToTakeApart() {
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("4"), d("10"), d("6")))).isNull();
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("5"), d("10"), d("6"))).contains("Only 4 kit(s)")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("1"), d("10"), d("10"))).contains("Only 0")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("0"), d("10"), d("0"))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("1.5"), d("10"), d("0"))).contains("whole")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkUnkits(d("10"), d("10"), d("0")))).isNull();
    }

    @Test
    void shareIsInProportionAndMustBeExact() {
        // 4 kits used 8 of a component: taking 1 kit apart returns 2, taking all returns 8
        assertThat(WhseKitRules.share(d("8"), d("4"), d("1")).compareTo(d("2")) == 0).isTrue();
        assertThat(WhseKitRules.share(d("8"), d("4"), d("4")).compareTo(d("8")) == 0).isTrue();
        assertThat(WhseKitRules.share(d("6"), d("4"), d("2")).compareTo(d("3")) == 0).isTrue();
        assertThat(WhseKitRules.share(d("6"), d("4"), d("1")).compareTo(d("1.5")) == 0).isTrue();
        // 1 of a component over 3 kits does not divide into thirds at three decimals
        assertThat(msg(() -> WhseKitRules.share(d("1"), d("3"), d("1"))).contains("not divide evenly")).isTrue();
        assertThat(WhseKitRules.share(d("1"), d("3"), d("3")).compareTo(d("1")) == 0).isTrue();
        assertThat(msg(() -> WhseKitRules.share(d("0.001"), d("4"), d("1"))) != null).isTrue();
        assertThat(WhseKitRules.share(d("0.003"), d("3"), d("1")).compareTo(d("0.001")) == 0).isTrue();
    }

    @Test
    void everyGroupHasExactlyOnePlaceToGoBack() {
        Set<String> groups = Set.of(WhseKitRules.groupKey(A, null), WhseKitRules.groupKey(B, LOT));
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(A, null, L1), new WhseKitRules.Return(B, LOT, L1))))).isNull();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(A, null, L1)))).contains("every component")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(A, null, L1), new WhseKitRules.Return(A, null, L1), new WhseKitRules.Return(B, LOT, L1)))).contains("two places")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(A, null, L1), new WhseKitRules.Return(B, null, L1)))).contains("did not use")).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(A, null, null), new WhseKitRules.Return(B, LOT, L1)))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of(new WhseKitRules.Return(null, null, L1)))) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, List.of())) != null).isTrue();
        assertThat(msg(() -> WhseKitRules.checkReturns(groups, null)) != null).isTrue();
        assertThat(WhseKitRules.unNumberFor(3)).isEqualTo("UKT00003");
        assertThat(WhseKitRules.groupKey(A, null).equals(WhseKitRules.groupKey(A, LOT))).isFalse();
    }

    private static String method(String src, String marker) {
        int i = src.indexOf(marker);
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void unbuildTakesKitsOutAndReturnsComponentsInTheirLots() throws Exception {
        String svc = strip(read("application/internal/WhseKitService.java"));
        String m = method(svc, "public Unbuild unbuild");
        assertThat(m.contains("FROM whse_kit_builds WHERE id = ? AND tenant_id = ? FOR UPDATE")).isTrue();
        assertThat(m.contains("SELECT coalesce(sum(qty_kits), 0) FROM whse_kit_unbuilds WHERE build_id = ? AND tenant_id = ?")).isTrue();
        assertThat(m.contains("WhseKitRules.checkUnkits(kits, built, already)")).isTrue();
        assertThat(m.contains("GROUP BY component_item_id, lot_id")).isTrue();
        assertThat(m.contains("WhseKitRules.checkReturns(groups, returns)")).isTrue();
        assertThat(m.contains("warehouses.add(warehouseOf(t, fromLocationId))")).isTrue();
        assertThat(m.contains("for (NewReturn r : newReturns) warehouses.add(warehouseOf(t, r.locationId()))")).isTrue();
        assertThat(m.contains("WhseKitRules.checkOneWarehouse(warehouses)")).isTrue();
        assertThat(m.contains("inventory.removeForUnkit(tenantId, clientId, kitItemId, fromLocationId, kits")).isTrue();
        assertThat(m.contains("WhseKitRules.share((BigDecimal) u[2], built, kits)")).isTrue();
        assertThat(m.contains("inventory.addFromUnkit(tenantId, clientId, item, where, lot, back")).isTrue();
        assertThat(m.contains("INSERT INTO whse_kit_unbuild_lines (id, tenant_id, unbuild_id")).isTrue();
        assertThat(m.contains("\"UKT:\" + id + \":KITS\"")).isTrue();
        assertThat(m.contains("\"UKT:\" + id + \":RET:\" + n")).isTrue();
        assertThat(m.contains("needActor(actor)")).isTrue();
        assertThat(m.contains("UPDATE whse_kit_builds") || m.contains("DELETE FROM whse_kit_build")).isFalse();
        assertThat(m.contains("whse_kit_unbuilds (id, tenant_id, number, build_id")).isTrue();
    }

    @Test
    void buildViewShowsHowManyAreTakenApart() throws Exception {
        String svc = strip(read("application/internal/WhseKitService.java"));
        assertThat(svc.contains("SELECT coalesce(sum(u.qty_kits), 0) FROM whse_kit_unbuilds u WHERE u.build_id = b.id AND u.tenant_id = b.tenant_id")).isTrue();
        assertThat(svc.contains("lines, rs.getBigDecimal(13))")).isTrue();
    }

    @Test
    void ledgerMethodsWriteUnkitRows() throws Exception {
        String inv = strip(read("application/internal/WhseInventoryService.java"));
        String out = inv.substring(inv.indexOf("public WhseInventory removeForUnkit"), inv.indexOf("public WhseInventory addFromUnkit"));
        assertThat(out.contains("STATUS_AVAILABLE")).isTrue();
        assertThat(out.contains("decreaseOnHandUnallocated(qty)")).isTrue();
        assertThat(out.contains("\"KIT_UNBUILD\", qty.negate()")).isTrue();
        String in = inv.substring(inv.indexOf("public WhseInventory addFromUnkit"));
        in = in.substring(0, in.indexOf("static String statusChangeType"));
        assertThat(in.contains("find(tenantId, clientId, itemId, locationId, WhseInventory.STATUS_AVAILABLE, lotId)")).isTrue();
        assertThat(in.contains("increaseOnHand(qty)")).isTrue();
        assertThat(in.contains("\"KIT_RETURN\", qty,")).isTrue();
    }

    @Test
    void migrationAndController() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1492__warehousing_unkit.sql"));
        assertThat(sql.contains("'KIT_USE', 'KIT_BUILD', 'KIT_UNBUILD', 'KIT_RETURN'")).isTrue();
        assertThat(sql.contains("'COUNT_VARIANCE',")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON whse_kit_unbuilds")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON whse_kit_unbuild_lines")).isTrue();
        assertThat(sql.contains("CHECK (qty_kits > 0)")).isTrue();
        assertThat(sql.contains("CHECK (qty_returned > 0)")).isTrue();
        String c = strip(read("api/WhseKitController.java"));
        assertThat(c.contains("UNBUILD = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        int at = c.indexOf(" unbuild(@PathVariable");
        assertThat(at > 0 && c.substring(at - 450, at).contains("@PreAuthorize(UNBUILD)")).isTrue();
        int at2 = c.indexOf(" unbuilds(");
        assertThat(at2 > 0 && c.substring(at2 - 400, at2).contains("@PreAuthorize(READ)")).isTrue();
        assertThat(c.split("featureGuard.requireModule\\(\"warehousing\"\\)", -1).length - 1).isEqualTo(8);
    }
}
