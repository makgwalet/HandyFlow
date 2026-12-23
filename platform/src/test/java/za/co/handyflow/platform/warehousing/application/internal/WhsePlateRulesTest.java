package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Plate contents (0986): the rules, and the wiring of the service, controller, void guard and migration. */
class WhsePlateRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static String method(String src, String marker) {
        int at = src.indexOf(marker);
        assertThat(at >= 0).isTrue();
        int from = src.lastIndexOf("@Transactional", at);
        int next = src.indexOf("@Transactional", at);
        return src.substring(from < 0 ? at : from, next < 0 ? src.length() : next);
    }

    @Test
    void quantityRules() {
        assertThat(msg(() -> WhsePlateRules.checkQty(d("1")))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("0.001")))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("12.500")))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("999999999")))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkQty(null)).contains("more than zero")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("0"))).contains("more than zero")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("-1"))).contains("more than zero")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("0.0001"))).contains("3 decimals")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkQty(d("1000000000"))).contains("too large")).isTrue();
    }

    @Test
    void fitRules() {
        assertThat(WhsePlateRules.free(d("10"), d("4")).compareTo(d("6")) == 0).isTrue();
        assertThat(WhsePlateRules.free(d("3"), d("5")).signum() == 0).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkFits(d("6"), d("10"), d("4")))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkFits(d("6.001"), d("10"), d("4"))).contains("Only 6 of this stock")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkFits(d("1"), d("3"), d("5"))).contains("Only 0 of")).isTrue();
        assertThat(WhsePlateRules.isShort(d("10"), d("10.001"))).isTrue();
        assertThat(WhsePlateRules.isShort(d("10"), d("10"))).isFalse();
        assertThat(WhsePlateRules.isShort(d("10"), d("9"))).isFalse();
    }

    @Test
    void locationWarehouseAndVoidRules() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(msg(() -> WhsePlateRules.checkSameLocation(null, a))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkSameLocation(a, a))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkSameLocation(a, b)).contains("one location")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkWarehouse(a, a))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkWarehouse(a, b)).contains("different warehouse")).isTrue();
        assertThat(msg(() -> WhsePlateRules.checkCanVoid(0))).isNull();
        assertThat(msg(() -> WhsePlateRules.checkCanVoid(1)).contains("IllegalStateException")).isTrue();
    }

    @Test
    void serviceWiring() throws Exception {
        String svc = strip(read("application/internal/WhsePlateStockService.java"));
        String set = method(svc, "public Contents setLine");
        for (String must : new String[]{"actor == null", "WhsePlateRules.checkQty(qty)", "FOR UPDATE", "FOR UPDATE OF i", "\"ISSUED\".equals(plate.get(0)[0])",
                "WhsePlateRules.checkWarehouse(", "WhsePlateRules.checkSameLocation(", "WhsePlateRules.checkFits(qty,", "plate_id <> ?", "pl.inventory_id <> ?",
                "INSERT INTO whse_plate_lines", "UPDATE whse_plate_lines SET qty = ?", "\"WHSE_PLATE_STOCK_SET\"", "tenant_id = ?"})
            assertThat(set.contains(must)).isTrue();
        assertThat(set.contains("FROM whse_license_plates WHERE id = ? AND tenant_id = ? FOR UPDATE\"")).isTrue();
        assertThat(set.contains("if (changed == 0) jdbc.update(\"INSERT INTO whse_plate_lines")).isTrue();
        assertThat(set.contains("UPDATE whse_inventory")).isFalse();
        assertThat(set.contains("whse_stock_movements")).isFalse();
        String rm = method(svc, "public Contents removeLine");
        assertThat(rm.contains("actor == null") && rm.contains("DELETE FROM whse_plate_lines") && rm.contains("\"WHSE_PLATE_STOCK_REMOVED\"") && rm.contains("FOR UPDATE")).isTrue();
        assertThat(rm.contains("if (n == 0) throw new ResourceNotFoundException(\"Stock on this plate\"")).isTrue();
        assertThat(svc.contains("ORDER BY it.sku, i.id")).isTrue();
        assertThat(svc.contains("lines.isEmpty() ? null : lines.get(0).locationId()")).isTrue();
        assertThat(svc.contains("pl.qty, i.qty_on_hand,")).isTrue();
        assertThat(svc.contains("WHERE x.inventory_id = i.id AND x.tenant_id = i.tenant_id)")).isTrue();
        assertThat(svc.contains("UPDATE whse_inventory") || svc.contains("INSERT INTO whse_stock_movements")).isFalse();
        assertThat(count(svc, "@Transactional(readOnly = true)")).isEqualTo(2);
        assertThat(svc.contains("toUpperCase(java.util.Locale.ROOT)") && svc.contains("n.length() > 20")).isTrue();
        assertThat(svc.contains("WhsePlateRules.isShort(onHand, all)")).isTrue();

        String lab = strip(read("application/internal/WhseLabelService.java"));
        String vd = method(lab, "public Plate voidPlate");
        assertThat(vd.indexOf("WhsePlateRules.checkCanVoid(plateStock.lineCount(t, id))") > vd.indexOf("already been voided")).isTrue();
        assertThat(vd.indexOf("WhsePlateRules.checkCanVoid") < vd.indexOf("UPDATE whse_license_plates SET status")).isTrue();
        assertThat(lab.contains("private final WhsePlateStockService plateStock;")).isTrue();
    }

    @Test
    void controllerWiring() throws Exception {
        String c = strip(read("api/WhsePlateStockController.java"));
        assertThat(c.contains("@RequestMapping(\"/api/v1/warehousing/plate-stock\")")).isTrue();
        assertThat(count(c, "featureGuard.requireModule(\"warehousing\")")).isEqualTo(4);
        assertThat(count(c, "@PreAuthorize(READ)")).isEqualTo(2);
        assertThat(count(c, "@PreAuthorize(CHANGE)")).isEqualTo(2);
        assertThat(c.contains("CHANGE = \"hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("TenantContext.getCurrentUserId()")).isTrue();
        assertThat(count(c, "TenantContext.getCurrentUserId()")).isEqualTo(2);
    }

    @Test
    void migrationWiring() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1496__warehousing_plate_contents.sql"));
        for (String must : new String[]{"CREATE TABLE IF NOT EXISTS whse_plate_lines", "REFERENCES whse_license_plates (id)", "REFERENCES whse_inventory (id)",
                "UNIQUE (plate_id, inventory_id)", "CHECK (qty > 0)", "NUMERIC(12,3)", "CREATE INDEX IF NOT EXISTS idx_whse_plate_lines_inventory"})
            assertThat(sql.contains(must)).isTrue();
        assertThat(sql.contains("DROP ") || sql.contains("ALTER TABLE whse_inventory")).isFalse();
    }
}
