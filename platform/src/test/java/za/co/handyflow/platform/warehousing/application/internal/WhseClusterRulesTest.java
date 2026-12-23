package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Cluster picking (0988): totes, stops and the wiring of the service and controller. */
class WhseClusterRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }

    private static final UUID O1 = UUID.fromString("00000000-0000-0000-0000-000000000001"), O2 = UUID.fromString("00000000-0000-0000-0000-000000000002"),
            O3 = UUID.fromString("00000000-0000-0000-0000-000000000003"), I1 = UUID.randomUUID(), I2 = UUID.randomUUID(), L1 = UUID.randomUUID(), L2 = UUID.randomUUID();

    private static WhseWaveRules.Task task(UUID order, String ref, UUID item, String sku, UUID loc, String code, int seq, String qty, String done) {
        return new WhseWaveRules.Task(UUID.randomUUID(), order, ref, item, sku, sku, null, null, loc, code, seq, d(qty), d(done), "PENDING");
    }

    @Test
    void totesAreNumberedByReference() {
        List<WhseClusterRules.Tote> t = WhseClusterRules.assignTotes(List.of(new WhseClusterRules.OrderRef(O1, "SO-30"), new WhseClusterRules.OrderRef(O2, "SO-10"), new WhseClusterRules.OrderRef(O3, "SO-20")));
        assertThat(t.size()).isEqualTo(3);
        assertThat(t.get(0).orderId()).isEqualTo(O2); assertThat(t.get(0).number()).isEqualTo(1);
        assertThat(t.get(1).orderId()).isEqualTo(O3); assertThat(t.get(1).number()).isEqualTo(2);
        assertThat(t.get(2).orderId()).isEqualTo(O1); assertThat(t.get(2).number()).isEqualTo(3);
        assertThat(t.get(0).orderReference()).isEqualTo("SO-10");
        // the same reference twice: by order id; a missing reference sorts first
        List<WhseClusterRules.Tote> same = WhseClusterRules.assignTotes(List.of(new WhseClusterRules.OrderRef(O2, "SO-1"), new WhseClusterRules.OrderRef(O1, "SO-1"), new WhseClusterRules.OrderRef(O3, null)));
        assertThat(same.get(0).orderId()).isEqualTo(O3); assertThat(same.get(1).orderId()).isEqualTo(O1); assertThat(same.get(2).orderId()).isEqualTo(O2);
        assertThat(WhseClusterRules.assignTotes(List.of()).isEmpty()).isTrue();
    }

    @Test
    void onlyReleasedWaves() {
        assertThat(msg(() -> WhseClusterRules.requireReleased("RELEASED"))).isNull();
        assertThat(msg(() -> WhseClusterRules.requireReleased("DRAFT")).contains("this one is draft")).isTrue();
        assertThat(msg(() -> WhseClusterRules.requireReleased("CANCELLED")).contains("cancelled")).isTrue();
    }

    @Test
    void stopsShowEachToteShare() {
        List<WhseWaveRules.PickLine> lines = WhseWaveRules.combine(List.of(
                task(O1, "SO-30", I1, "AAA", L1, "A-01", 1, "5", "1"), task(O2, "SO-10", I1, "AAA", L1, "A-01", 1, "3", "0"),
                task(O1, "SO-30", I2, "BBB", L2, "B-01", 2, "2", "0")));
        List<WhseClusterRules.Tote> totes = WhseClusterRules.assignTotes(List.of(new WhseClusterRules.OrderRef(O1, "SO-30"), new WhseClusterRules.OrderRef(O2, "SO-10"), new WhseClusterRules.OrderRef(O3, "SO-20")));
        List<WhseClusterRules.Stop> stops = WhseClusterRules.stops(lines, totes);
        assertThat(stops.size()).isEqualTo(2);
        assertThat(stops.get(0).stop()).isEqualTo(1); assertThat(stops.get(1).stop()).isEqualTo(2);
        assertThat(stops.get(0).line().sku()).isEqualTo("AAA");
        assertThat(stops.get(0).totes().size()).isEqualTo(2);
        assertThat(stops.get(0).totes().get(0).tote()).isEqualTo(1); // SO-10 first
        assertThat(stops.get(0).totes().get(0).orderReference()).isEqualTo("SO-10");
        assertThat(stops.get(0).totes().get(0).qty().compareTo(d("3")) == 0).isTrue();
        assertThat(stops.get(0).totes().get(1).tote()).isEqualTo(3);
        assertThat(stops.get(0).totes().get(1).qty().compareTo(d("5")) == 0).isTrue();
        assertThat(stops.get(0).totes().get(1).qtyDone().compareTo(d("1")) == 0).isTrue();
        assertThat(stops.get(0).totes().get(1).status()).isEqualTo("PENDING");
        assertThat(stops.get(1).totes().size()).isEqualTo(1);
        assertThat(msg(() -> WhseClusterRules.stops(lines, List.of(totes.get(0)))).contains("not in the wave")).isTrue();

        List<WhseClusterRules.ToteTotal> tot = WhseClusterRules.totals(totes, stops);
        assertThat(tot.size()).isEqualTo(3);
        assertThat(tot.get(0).tote()).isEqualTo(1); assertThat(tot.get(0).stops()).isEqualTo(1); assertThat(tot.get(0).units().compareTo(d("3")) == 0).isTrue();
        assertThat(tot.get(1).tote()).isEqualTo(2); assertThat(tot.get(1).stops()).isEqualTo(0); assertThat(tot.get(1).units().signum()).isEqualTo(0); // an order with nothing to pick still has a tote
        assertThat(tot.get(2).tote()).isEqualTo(3); assertThat(tot.get(2).stops()).isEqualTo(2); assertThat(tot.get(2).units().compareTo(d("7")) == 0).isTrue();
        assertThat(tot.get(2).unitsDone().compareTo(d("1")) == 0).isTrue();
        assertThat(tot.get(0).orderReference()).isEqualTo("SO-10");
    }

    @Test
    void totesAtAStopAreInToteOrderEvenWhenReferencesMatch() {
        // two orders with the same reference: the stop lists them in tote order, not in the order the tasks came
        List<WhseWaveRules.PickLine> lines = WhseWaveRules.combine(List.of(task(O2, "SO-1", I1, "AAA", L1, "A-01", 1, "2", "0"), task(O1, "SO-1", I1, "AAA", L1, "A-01", 1, "4", "0")));
        List<WhseClusterRules.Tote> totes = WhseClusterRules.assignTotes(List.of(new WhseClusterRules.OrderRef(O2, "SO-1"), new WhseClusterRules.OrderRef(O1, "SO-1")));
        List<WhseClusterRules.ToteQty> q = WhseClusterRules.stops(lines, totes).get(0).totes();
        assertThat(q.get(0).tote()).isEqualTo(1); assertThat(q.get(0).orderId()).isEqualTo(O1);
        assertThat(q.get(1).tote()).isEqualTo(2); assertThat(q.get(1).orderId()).isEqualTo(O2);
    }

    @Test
    void wiring() throws Exception {
        String svc = strip(read("application/internal/WhseWaveService.java"));
        int at = svc.indexOf("public Cluster cluster");
        assertThat(at > 0).isTrue();
        String m = svc.substring(svc.lastIndexOf("@Transactional", at), svc.indexOf("\n    }", at));
        assertThat(m.contains("@Transactional(readOnly = true)")).isTrue();
        assertThat(m.indexOf("requireReleased(d.summary().status())") > m.indexOf("get(tenantId, waveId)")).isTrue();
        assertThat(m.contains("WhseClusterRules.assignTotes(") && m.contains("WhseClusterRules.stops(d.pickList(), totes)") && m.contains("WhseClusterRules.totals(totes, stops)")).isTrue();
        assertThat(m.contains("o.orderId(), o.orderReference()")).isTrue();
        assertThat(m.contains("jdbc.update")).isFalse();
        String c = strip(read("api/WhseWaveController.java"));
        int g = c.indexOf("@GetMapping(\"/{id}/cluster\")");
        assertThat(g > 0).isTrue();
        String cm = c.substring(g, c.indexOf("}", c.indexOf("service.cluster", g)));
        assertThat(cm.contains("@PreAuthorize(READ)") && cm.contains("featureGuard.requireModule(\"warehousing\")") && cm.contains("service.cluster(TenantContext.getTenantIdAsObject(), id)")).isTrue();
        assertThat(count(c, "@PreAuthorize(READ)")).isEqualTo(3);
    }
}
