package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Plate moves that carry stock (1012): the rules, and the wiring of the service and endpoint. */
class WhsePlateMoveRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }

    private final UUID wh = UUID.randomUUID(), here = UUID.randomUUID(), there = UUID.randomUUID();

    @Test
    void aPlateMovesOnlyWhenIssuedHoldingStockAndGoingElsewhereInItsWarehouse() {
        assertThat(WhsePlateMoveRules.problem("ISSUED", 2, wh, here, there, wh)).isNull();
        assertThat(WhsePlateMoveRules.problem("VOIDED", 2, wh, here, there, wh)).isEqualTo("This plate has been voided.");
        assertThat(WhsePlateMoveRules.problem("ISSUED", 0, wh, null, there, wh)).isEqualTo("There is no stock recorded on this plate, so there is nothing to move.");
        assertThat(WhsePlateMoveRules.problem("ISSUED", 1, wh, here, null, wh)).isEqualTo("Choose where the plate is going.");
        assertThat(WhsePlateMoveRules.problem("ISSUED", 1, wh, here, there, UUID.randomUUID())).isEqualTo("This plate was issued for a different warehouse than that location.");
        assertThat(WhsePlateMoveRules.problem("ISSUED", 1, wh, here, here, wh)).isEqualTo("The plate is already at that location.");
    }

    @Test
    void whatCanBeMovedIsOnHandLessAllocated() {
        assertThat(WhsePlateMoveRules.movable(d("10"), d("3")).compareTo(d("7")) == 0).isTrue();
        assertThat(WhsePlateMoveRules.movable(d("2"), d("5")).signum() == 0).isTrue();
        assertThat(WhsePlateMoveRules.shortage("A1", d("7"), d("10"), d("3"))).isNull();
        assertThat(WhsePlateMoveRules.shortage("A1", d("7.001"), d("10"), d("3"))).isEqualTo(
                "A1: the plate says 7.001 but only 7 is free to move (the rest is used or allocated). Nothing was moved; correct the plate first.");
        assertThat(WhsePlateMoveRules.shortage("A1", d("1"), d("0"), d("0")) != null).isTrue();
    }

    @Test
    void theServiceMovesThroughTheLedgerAllOrNothing() throws Exception {
        String svc = strip(read("application/internal/WhsePlateStockService.java"));
        int a = svc.indexOf("public Contents move(");
        assertThat(a >= 0).isTrue();
        String m = svc.substring(a, svc.indexOf("public int lineCount", a));
        assertThat(svc.lastIndexOf("@Transactional", a) > svc.lastIndexOf("}", a - 1) - 400 && !svc.substring(svc.lastIndexOf("@Transactional", a), a).contains("readOnly")).isTrue();
        assertThat(m.contains("actor == null") && m.contains("FOR UPDATE")).isTrue();
        assertThat(m.contains("inventoryService.transfer(") && m.contains("\"TRANSFER\", \"LICENCE_PLATE\", plateId, plateNumber")).isTrue();
        assertThat(m.contains("UPDATE whse_plate_lines SET inventory_id = ?")).isTrue();
        assertThat(m.contains("dest.getId()")).isTrue();
        assertThat(m.contains("WhsePlateMoveRules.problem(") && m.contains("WhsePlateMoveRules.shortage(")).isTrue();
        assertThat(m.contains("WhsePutawayRules.problem(cand.get(0), r.qty())")).isTrue();
        // every shortage is checked before the first transfer
        assertThat(m.indexOf("WhsePlateMoveRules.shortage(") < m.indexOf("inventoryService.transfer(")).isTrue();
        assertThat(m.indexOf("WhsePlateMoveRules.problem(") < m.indexOf("inventoryService.transfer(")).isTrue();
        assertThat(m.contains("if (why != null) throw new IllegalStateException(why + \" Nothing was moved.\")")).isTrue();
        assertThat(m.contains("if (short1 != null) throw new IllegalStateException(short1)")).isTrue();
        assertThat(m.contains("if (problem != null) throw new IllegalStateException(problem)")).isTrue();
        assertThat(m.contains("\"WHSE_PLATE_MOVED\"")).isTrue();
        assertThat(m.contains("INSERT INTO whse_stock_movements") || m.contains("UPDATE whse_inventory")).isFalse();
        assertThat(m.contains("catch")).isFalse();
        assertThat(m.contains("\"plate:\" + moveRef + \":\" + r.inventoryId()")).isTrue();
        assertThat(svc.contains("private final WhseInventoryService inventoryService;")).isTrue();
        // recording stock on a plate still moves nothing
        String set = svc.substring(svc.indexOf("public Contents setLine("), svc.indexOf("public Contents removeLine("));
        assertThat(set.contains("inventoryService")).isFalse();
    }

    @Test
    void theEndpointNeedsAMoveRightNotJustReceiving() throws Exception {
        String c = strip(read("api/WhsePlateStockController.java"));
        assertThat(c.contains("MOVE = \"hasAnyAuthority('WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("@PostMapping(\"/{plateId}/move\")")).isTrue();
        assertThat(count(c, "@PreAuthorize(MOVE)")).isEqualTo(1);
        assertThat(c.contains("record MoveRequest(@NotNull UUID toLocationId)")).isTrue();
        int at = c.indexOf("public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> move(");
        assertThat(c.substring(at).contains("featureGuard.requireModule(\"warehousing\")") && c.substring(at).contains("service.move(")).isTrue();
        assertThat(c.substring(at).contains("TenantContext.getCurrentUserId()")).isTrue();
    }
}
