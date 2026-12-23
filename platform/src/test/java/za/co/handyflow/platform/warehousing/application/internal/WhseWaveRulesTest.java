package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Pick waves (0981): the rules, the combined pick list, and the wiring of the service, controller and migration. */
class WhseWaveRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final UUID ITEM_A = UUID.randomUUID(), ITEM_B = UUID.randomUUID(), LOT = UUID.randomUUID();
    private static final UUID LOC1 = UUID.randomUUID(), LOC2 = UUID.randomUUID(), LOC3 = UUID.randomUUID();
    private static final UUID O1 = UUID.randomUUID(), O2 = UUID.randomUUID();

    private static WhseWaveRules.Task task(UUID order, String ref, UUID item, String sku, UUID lot, String lotNo, UUID loc, String code, Integer seq, String qty, String done, String status) {
        return new WhseWaveRules.Task(UUID.randomUUID(), order, ref, item, sku, "d", lot, lotNo, loc, code, seq, d(qty), d(done), status);
    }

    @Test
    void numbersAndOrderChecks() {
        assertThat(WhseWaveRules.numberFor(1)).isEqualTo("WVE00001");
        assertThat(WhseWaveRules.numberFor(99_999_999L)).isEqualTo("WVE99999999");
        assertThat(msg(() -> WhseWaveRules.numberFor(0)) != null).isTrue();
        assertThat(msg(() -> WhseWaveRules.numberFor(100_000_000L)) != null).isTrue();
        List<UUID> fifty = new ArrayList<>();
        for (int i = 0; i < 50; i++) fifty.add(UUID.randomUUID());
        assertThat(msg(() -> WhseWaveRules.checkOrders(fifty))).isNull();
        List<UUID> fiftyOne = new ArrayList<>(fifty); fiftyOne.add(UUID.randomUUID());
        assertThat(msg(() -> WhseWaveRules.checkOrders(fiftyOne)).contains("at most 50")).isTrue();
        assertThat(msg(() -> WhseWaveRules.checkOrders(List.of())).contains("at least one")).isTrue();
        assertThat(msg(() -> WhseWaveRules.checkOrders(null)).contains("at least one")).isTrue();
        assertThat(msg(() -> WhseWaveRules.checkOrders(List.of(O1, O1))).contains("twice")).isTrue();
        assertThat(msg(() -> WhseWaveRules.checkOrders(List.of(O1)))).isNull();
    }

    @Test
    void notesAndStatusRules() {
        assertThat(msg(() -> WhseWaveRules.checkNotes("x".repeat(1000)))).isNull();
        assertThat(msg(() -> WhseWaveRules.checkNotes("x".repeat(1001))) != null).isTrue();
        assertThat(msg(() -> WhseWaveRules.checkNotes(null))).isNull();
        assertThat(msg(() -> WhseWaveRules.requireDraft("DRAFT", "released"))).isNull();
        assertThat(msg(() -> WhseWaveRules.requireDraft("RELEASED", "cancelled")).contains("Only a draft wave can be cancelled; this one is released")).isTrue();
        assertThat(msg(() -> WhseWaveRules.requireDraft("CANCELLED", "changed")).contains("cancelled.")).isTrue();
        assertThat(msg(() -> WhseWaveRules.requirePending("SO-1", "PENDING"))).isNull();
        assertThat(msg(() -> WhseWaveRules.requirePending("SO-1", "PICKING")).contains("Order SO-1 is picking; only pending orders")).isTrue();
        assertThat(msg(() -> WhseWaveRules.requirePending(null, "SHIPPED")).contains("Order is shipped")).isTrue();
    }

    @Test
    void combineGroupsTheSameStop() {
        List<WhseWaveRules.PickLine> l = WhseWaveRules.combine(List.of(
                task(O2, "SO-2", ITEM_A, "A", null, null, LOC1, "A-01", 10, "3", "1", "IN_PROGRESS"),
                task(O1, "SO-1", ITEM_A, "A", null, null, LOC1, "A-01", 10, "5", "0", "OPEN")));
        assertThat(l.size()).isEqualTo(1);
        assertThat(l.get(0).qty().compareTo(d("8")) == 0).isTrue();
        assertThat(l.get(0).qtyDone().compareTo(d("1")) == 0).isTrue();
        assertThat(l.get(0).orders().size()).isEqualTo(2);
        assertThat(l.get(0).orders().get(0).orderReference()).isEqualTo("SO-1"); // shares sorted by order reference
        assertThat(l.get(0).orders().get(1).qtyDone().compareTo(d("1")) == 0).isTrue();
    }

    @Test
    void combineKeepsDifferentItemsLotsAndLocationsApart() {
        List<WhseWaveRules.PickLine> l = WhseWaveRules.combine(List.of(
                task(O1, "SO-1", ITEM_A, "A", null, null, LOC1, "A-01", 10, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_B, "B", null, null, LOC1, "A-01", 10, "1", "0", "OPEN"),
                task(O2, "SO-2", ITEM_A, "A", LOT, "L1", LOC1, "A-01", 10, "1", "0", "OPEN"),
                task(O2, "SO-2", ITEM_A, "A", null, null, LOC2, "B-01", 20, "1", "0", "OPEN")));
        assertThat(l.size()).isEqualTo(4);
    }

    @Test
    void combineLeavesOutCancelledAndKeepsShortAndDone() {
        List<WhseWaveRules.PickLine> l = WhseWaveRules.combine(List.of(
                task(O1, "SO-1", ITEM_A, "A", null, null, LOC1, "A-01", 10, "5", "0", "CANCELLED"),
                task(O2, "SO-2", ITEM_A, "A", null, null, LOC1, "A-01", 10, "2", "2", "DONE"),
                task(O1, "SO-1", ITEM_B, "B", null, null, LOC2, "B-01", 20, "4", "1", "SHORT")));
        assertThat(l.size()).isEqualTo(2);
        assertThat(l.get(0).qty().compareTo(d("2")) == 0).isTrue();
        assertThat(l.get(1).orders().get(0).status()).isEqualTo("SHORT");
        assertThat(WhseWaveRules.combine(List.of()).isEmpty()).isTrue();
        assertThat(WhseWaveRules.combine(List.of(task(O1, "SO-1", ITEM_A, "A", null, null, LOC1, "A-01", 10, "5", "0", "CANCELLED"))).isEmpty()).isTrue();
    }

    @Test
    void combineIsInWalkingOrder() {
        List<WhseWaveRules.PickLine> l = WhseWaveRules.combine(List.of(
                task(O1, "SO-1", ITEM_A, "A", null, null, LOC3, "Z-99", null, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_B, "B", null, null, LOC2, "B-01", 20, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_A, "A", null, null, LOC1, "A-01", 10, "1", "0", "OPEN")));
        assertThat(l.get(0).locationCode()).isEqualTo("A-01");
        assertThat(l.get(1).locationCode()).isEqualTo("B-01");
        assertThat(l.get(2).locationCode()).isEqualTo("Z-99"); // no walking order: last
        // same walking number: by location code, then SKU, then lot
        List<WhseWaveRules.PickLine> t = WhseWaveRules.combine(List.of(
                task(O1, "SO-1", ITEM_B, "0", null, null, LOC2, "B-01", 5, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_A, "A", LOT, "L2", LOC1, "A-01", 5, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_A, "A", UUID.randomUUID(), "L1", LOC1, "A-01", 5, "1", "0", "OPEN"),
                task(O1, "SO-1", ITEM_B, "A0", null, null, LOC1, "A-01", 5, "1", "0", "OPEN")));
        assertThat(t.get(0).sku()).isEqualTo("A"); assertThat(t.get(0).lotNumber()).isEqualTo("L1");
        assertThat(t.get(1).lotNumber()).isEqualTo("L2");
        assertThat(t.get(2).sku()).isEqualTo("A0");
        assertThat(t.get(3).locationCode()).isEqualTo("B-01");
    }

    // ── wiring ────────────────────────────────────────────────────────────

    private static String method(String src, String marker) {
        int i = src.indexOf(marker);
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void serviceWiring() throws Exception {
        String svc = strip(read("application/internal/WhseWaveService.java"));
        String create = method(svc, "public Detail create");
        assertThat(create.contains("needActor(actor)")).isTrue();
        assertThat(create.contains("WhseWaveRules.checkOrders(orderIds)")).isTrue();
        assertThat(create.contains("WhseWaveRules.checkNotes(notes)")).isTrue();
        assertThat(create.contains("checkOrders(t, clientId, orderIds, null)")).isTrue();
        assertThat(create.contains("WhseWaveRules.numberFor(sequences.nextValue(tenantId, SEQUENCE))")).isTrue();
        assertThat(create.contains("'DRAFT'")).isTrue();
        assertThat(create.contains("\"WHSE_WAVE_CREATED\"")).isTrue();
        String chk = svc.substring(svc.indexOf("private List<OrderFacts> checkOrders"), svc.indexOf("public Detail create") - 20);
        assertThat(chk.contains("FOR UPDATE")).isTrue();
        assertThat(chk.contains("!o.clientId().equals(clientId)")).isTrue();
        assertThat(chk.contains("WhseWaveRules.requirePending(o.reference(), o.status())")).isTrue();
        assertThat(chk.contains("x.order_id = ? AND x.live\",")).isTrue();
        assertThat(chk.contains("x.live AND x.wave_id <> ?")).isTrue();
        assertThat(chk.contains("if (!other.isEmpty()) throw new IllegalStateException")).isTrue();
        assertThat(chk.contains("is already in wave")).isTrue();
        assertThat(chk.contains("WHERE tenant_id = ? AND id IN (")).isTrue();
        String add = method(svc, "public Detail addOrders");
        assertThat(add.contains("WhseWaveRules.requireDraft(lockStatus(t, waveId), \"changed\")")).isTrue();
        assertThat(add.contains("liveCount(waveId) + orderIds.size() > WhseWaveRules.MAX_ORDERS")).isTrue();
        assertThat(add.contains("checkOrders(t, clientId, orderIds, waveId)")).isTrue();
        assertThat(add.contains("ON CONFLICT (wave_id, order_id) DO UPDATE SET live = TRUE")).isTrue();
        String rem = method(svc, "public Detail removeOrder");
        assertThat(rem.contains("WhseWaveRules.requireDraft(lockStatus(t, waveId), \"changed\")")).isTrue();
        assertThat(rem.contains("liveCount(waveId) <= 1")).isTrue();
        assertThat(rem.contains("SET live = FALSE WHERE wave_id = ? AND tenant_id = ? AND order_id = ? AND live")).isTrue();
        assertThat(rem.contains("if (n == 0) throw new ResourceNotFoundException")).isTrue();
        assertThat(rem.contains("DELETE")).isFalse();
        String cancel = method(svc, "public Detail cancel");
        assertThat(cancel.contains("WhseWaveRules.requireDraft(lockStatus(t, waveId), \"cancelled\")")).isTrue();
        assertThat(cancel.contains("SET status = 'CANCELLED'")).isTrue();
        assertThat(cancel.contains("UPDATE whse_pick_wave_orders SET live = FALSE WHERE wave_id = ? AND tenant_id = ?")).isTrue();
        String rel = method(svc, "public Detail release");
        assertThat(rel.contains("WhseWaveRules.requireDraft(lockStatus(t, waveId), \"released\")")).isTrue();
        assertThat(rel.contains("orders.startPicking(tenantId, id, actor, partial)")).isTrue();
        assertThat(rel.contains("ORDER BY added_at, order_id")).isTrue();
        assertThat(rel.contains("AND live ORDER")).isTrue();
        assertThat(rel.contains("SET status = 'RELEASED'")).isTrue();
        assertThat(rel.contains("if (ids.isEmpty()) throw new IllegalStateException")).isTrue();
        assertThat(rel.indexOf("orders.startPicking") < rel.indexOf("SET status = 'RELEASED'")).isTrue();
        assertThat(count(svc, "@Transactional")).isEqualTo(count(svc, "@Transactional(readOnly = true)") + 5);
        String get = method(svc, "public Detail get");
        assertThat(get.contains("if (\"RELEASED\".equals(s.get(0).status()))")).isTrue();
        assertThat(get.contains("k.task_type = 'PICK'")).isTrue();
        assertThat(get.contains("WhseWaveRules.combine(tasks)")).isTrue();
        assertThat(get.contains("x.live ORDER BY x.added_at, o.order_reference")).isTrue();
        assertThat(get.contains("x.live GROUP BY i.id")).isTrue();
        assertThat(svc.contains("startPicking(tenantId, id, actor, partial)")).isTrue();
    }

    @Test
    void migrationAndController() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1494__warehousing_pick_waves.sql"));
        assertThat(sql.contains("UNIQUE (tenant_id, number)")).isTrue();
        assertThat(sql.contains("CHECK (status IN ('DRAFT', 'RELEASED', 'CANCELLED'))")).isTrue();
        assertThat(sql.contains("ON whse_pick_wave_orders (tenant_id, order_id) WHERE live")).isTrue();
        assertThat(sql.contains("PRIMARY KEY (wave_id, order_id)")).isTrue();
        String c = strip(read("api/WhseWaveController.java"));
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("WORK = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        String[][] map = {{" list(", "READ"}, {" get(", "READ"}, {" create(", "WORK"}, {" addOrders(", "WORK"}, {" removeOrder(", "WORK"}, {" release(", "WORK"}, {" cancel(", "WORK"}, {" cluster(", "READ"}};
        for (String[] p : map) {
            int at = c.indexOf(p[0]);
            assertThat(at > 0 && c.substring(Math.max(0, at - 450), at).contains("@PreAuthorize(" + p[1] + ")")).isTrue();
        }
        assertThat(count(c, "featureGuard.requireModule(\"warehousing\")")).isEqualTo(8);
        assertThat(c.contains("Boolean.TRUE.equals(req.allowPartial())")).isTrue();
        assertThat(c.contains("@DeleteMapping(\"/{id}/orders/{orderId}\")")).isTrue();
    }
}
