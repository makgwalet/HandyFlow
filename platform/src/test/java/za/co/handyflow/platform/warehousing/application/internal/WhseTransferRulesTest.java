package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Transfer orders (0972): the rules, and that the service and controller are wired to the ledger and the rights as designed. */
class WhseTransferRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), I = UUID.randomUUID(), L = UUID.randomUUID(), LOT = UUID.randomUUID();

    @Test
    void warehousesMustDiffer() {
        assertThat(msg(() -> WhseTransferRules.checkHeader(A, B))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkHeader(A, A)).startsWith("IllegalArgumentException:The two warehouses must be different")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkHeader(null, B)) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkHeader(A, null)) != null).isTrue();
    }

    @Test
    void quantityRules() {
        assertThat(msg(() -> WhseTransferRules.checkQty(d("0.001")))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("9999999")))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("10000000"))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("0"))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("-1"))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkQty(null)) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("1.0001"))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkQty(d("1.2500")))).isNull();
    }

    @Test
    void lineRules() {
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(new WhseTransferRules.Line(I, null, L, d("5")))))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of())) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkLines(null)) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(new WhseTransferRules.Line(null, null, L, d("5"))))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(new WhseTransferRules.Line(I, null, null, d("5"))))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(new WhseTransferRules.Line(I, null, L, d("0"))))) != null).isTrue();
        // same item+lot+location twice is refused; a different lot or location is fine
        WhseTransferRules.Line one = new WhseTransferRules.Line(I, LOT, L, d("1"));
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(one, one))).contains("two lines")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(one, new WhseTransferRules.Line(I, null, L, d("1")))))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkLines(List.of(one, new WhseTransferRules.Line(I, LOT, UUID.randomUUID(), d("1")))))).isNull();
        List<WhseTransferRules.Line> many = new ArrayList<>();
        for (int n = 0; n < 200; n++) many.add(new WhseTransferRules.Line(UUID.randomUUID(), null, L, d("1")));
        assertThat(msg(() -> WhseTransferRules.checkLines(many))).isNull();
        many.add(new WhseTransferRules.Line(UUID.randomUUID(), null, L, d("1")));
        assertThat(msg(() -> WhseTransferRules.checkLines(many)).contains("at most 200")).isTrue();
    }

    @Test
    void itemRules() {
        assertThat(msg(() -> WhseTransferRules.checkItem("X", false, false, null))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkItem("X", true, false, LOT))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkItem("X", false, true, null)).contains("serial-tracked")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkItem("X", true, true, LOT)).contains("serial-tracked")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkItem("X", true, false, null)).contains("Choose the lot")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkItem("X", false, false, LOT)).contains("not lot-tracked")).isTrue();
    }

    @Test
    void statusRules() {
        assertThat(msg(() -> WhseTransferRules.checkDispatch("DRAFT"))).isNull();
        for (String s : List.of("IN_TRANSIT", "RECEIVED", "CANCELLED")) {
            assertThat(msg(() -> WhseTransferRules.checkDispatch(s)).startsWith("IllegalStateException:")).isTrue();
            assertThat(msg(() -> WhseTransferRules.checkCancel(s)).startsWith("IllegalStateException:")).isTrue();
        }
        assertThat(msg(() -> WhseTransferRules.checkCancel("DRAFT"))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkCancel("IN_TRANSIT")).contains("receive the stock or send it back")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkCancel("RECEIVED")).contains("receive the stock")).isFalse();
        assertThat(msg(() -> WhseTransferRules.checkDispatch("IN_TRANSIT")).contains("in transit")).isTrue();
    }

    @Test
    void moveRules() {
        assertThat(WhseTransferRules.remaining(d("10"), d("3"), d("2")).compareTo(d("5")) == 0).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("IN_TRANSIT", d("5"), d("5")))).isNull();
        assertThat(msg(() -> WhseTransferRules.checkMove("IN_TRANSIT", d("5.001"), d("5"))).contains("Only 5 is still on its way")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("DRAFT", d("1"), d("5"))).startsWith("IllegalStateException:")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("RECEIVED", d("1"), d("5"))).startsWith("IllegalStateException:")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("CANCELLED", d("1"), d("5"))).startsWith("IllegalStateException:")).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("IN_TRANSIT", d("0"), d("5"))) != null).isTrue();
        assertThat(msg(() -> WhseTransferRules.checkMove("IN_TRANSIT", d("1"), d("0"))) != null).isTrue();
    }

    @Test
    void completeOnlyWhenEveryLineIsSettled() {
        assertThat(WhseTransferRules.complete(List.of(d("0"), d("0.000")))).isTrue();
        assertThat(WhseTransferRules.complete(List.of(d("0"), d("0.001")))).isFalse();
        assertThat(WhseTransferRules.complete(List.of())).isFalse();
        assertThat(WhseTransferRules.numberFor(7)).isEqualTo("TRF00007");
    }

    // ── wiring ────────────────────────────────────────────────────────────

    private static String method(String src, String name) {
        int i = src.indexOf(name + "(");
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void dispatchTakesStockOutAndMarksInTransit() throws Exception {
        String svc = strip(read("application/internal/WhseTransferService.java"));
        String m = method(svc, "public Detail dispatch");
        assertThat(m.contains("WhseTransferRules.checkDispatch(h.status())")).isTrue();
        assertThat(m.contains("inventory.removeForTransfer(")).isTrue();
        assertThat(m.contains("\"TRF:\" + l.id() + \":OUT\"")).isTrue();
        assertThat(m.contains("SET qty_sent = qty_planned WHERE")).isTrue();
        assertThat(m.contains("status = 'IN_TRANSIT'")).isTrue();
        assertThat(m.contains("addFromTransfer")).isFalse();
        assertThat(m.contains("needActor(actor)")).isTrue();
        assertThat(m.contains("h.fromWarehouseId(), \"The location to send from\"")).isTrue();
    }

    @Test
    void receiveGoesToDestinationAndSendBackToSource() throws Exception {
        String svc = strip(read("application/internal/WhseTransferService.java"));
        String m = method(svc, "private Detail arrive");
        assertThat(m.contains("receive ? h.toWarehouseId() : h.fromWarehouseId()")).isTrue();
        assertThat(m.contains("WhseTransferRules.checkMove(h.status(), qty, remaining)")).isTrue();
        assertThat(m.contains("inventory.addFromTransfer(")).isTrue();
        assertThat(m.contains("qty_received = qty_received + ?")).isTrue();
        assertThat(m.contains("qty_returned = qty_returned + ?")).isTrue();
        assertThat(m.contains("WhseTransferRules.complete(left)")).isTrue();
        assertThat(m.contains("status = 'RECEIVED'")).isTrue();
        assertThat(m.contains("FOR UPDATE") || svc.contains("FOR UPDATE")).isTrue();
        assertThat(svc.contains("return arrive(tenantId, id, lineId, qty, toLocationId, actor, true)")).isTrue();
        assertThat(svc.contains("return arrive(tenantId, id, lineId, qty, toLocationId, actor, false)")).isTrue();
    }

    @Test
    void cancelOnlyDraftAndNoStockMoves() throws Exception {
        String svc = strip(read("application/internal/WhseTransferService.java"));
        String m = method(svc, "public Detail cancel");
        assertThat(m.contains("WhseTransferRules.checkCancel(h.status())")).isTrue();
        assertThat(m.contains("inventory.")).isFalse();
        assertThat(svc.contains("lock(t, id)") && svc.contains("FROM whse_transfer_orders WHERE id = ? AND tenant_id = ? FOR UPDATE")).isTrue();
    }

    @Test
    void createChecksClientItemLotLocationAndWarehouse() throws Exception {
        String svc = strip(read("application/internal/WhseTransferService.java"));
        String m = method(svc, "public Detail create");
        assertThat(m.contains("WhseTransferRules.checkHeader(fromWarehouseId, toWarehouseId)")).isTrue();
        assertThat(m.contains("WhseTransferRules.checkLines(lines)")).isTrue();
        assertThat(m.contains("requireActiveWarehouse(t, fromWarehouseId")).isTrue();
        assertThat(m.contains("requireActiveWarehouse(t, toWarehouseId")).isTrue();
        assertThat(m.contains("checkLine(t, clientId, fromWarehouseId, l)")).isTrue();
        assertThat(m.contains("inventory.")).isFalse();
        assertThat(svc.contains("AND client_id = ? AND active AND deleted_at IS NULL")).isTrue();
        assertThat(svc.contains("AND client_id = ? AND item_id = ?")).isTrue();
        assertThat(svc.contains("AND warehouse_id = ? AND active AND deleted_at IS NULL")).isTrue();
    }

    @Test
    void ledgerMethodsWriteOneTransferRowAndKeepRulesOfStock() throws Exception {
        String inv = strip(read("application/internal/WhseInventoryService.java"));
        String out = inv.substring(inv.indexOf("public WhseInventory removeForTransfer"), inv.indexOf("public WhseInventory addFromTransfer"));
        assertThat(out.contains("STATUS_AVAILABLE")).isTrue();
        assertThat(out.contains("decreaseOnHandUnallocated(qty)")).isTrue();
        assertThat(out.contains("\"TRANSFER\", qty.negate()")).isTrue();
        String in = inv.substring(inv.indexOf("public WhseInventory addFromTransfer"));
        in = in.substring(0, in.indexOf("public WhseInventory removeForKit"));
        assertThat(in.contains("STATUS_AVAILABLE")).isTrue();
        assertThat(in.contains("increaseOnHand(qty)")).isTrue();
        assertThat(in.contains("\"TRANSFER\", qty,")).isTrue();
    }

    @Test
    void controllerRights() throws Exception {
        String c = strip(read("api/WhseTransferController.java"));
        assertThat(c.contains("SEND = \"hasAnyAuthority('WAREHOUSING_DISPATCH','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("ARRIVE = \"hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        for (String[] p : new String[][]{{"create(", "SEND"}, {"dispatch(", "SEND"}, {"cancel(", "SEND"}, {"receive(", "ARRIVE"}, {"sendBack(", "ARRIVE"}, {"list(", "READ"}, {"inTransit(", "READ"}, {"get(", "READ"}}) {
            int i = c.indexOf("ResponseEntity<ApiResponse<" , c.indexOf(" " + p[0]) - 120 < 0 ? 0 : c.indexOf(" " + p[0]) - 120);
            String before = c.substring(Math.max(0, c.indexOf(" " + p[0]) - 400), c.indexOf(" " + p[0]));
            assertThat(before.contains("@PreAuthorize(" + p[1] + ")")).isTrue();
            assertThat(i >= 0).isTrue();
        }
        assertThat(c.split("featureGuard.requireModule\\(\"warehousing\"\\)", -1).length - 1).isEqualTo(8);
    }
}
