package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pick waves: a group of PENDING orders of one client that is started together and walked as one combined pick list. Releasing a wave runs the existing
 * start-picking for each order, in one transaction (if one order cannot start, none does). The combined list is a guide built from the orders' pick tasks;
 * picks are still recorded per order. Every step is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseWaveService {

    private static final String SEQUENCE = "WAREHOUSING_WAVE";

    private final JdbcTemplate jdbc;
    private final WhseOutboundOrderService orders;
    private final TenantSequenceService sequences;

    public record Summary(UUID id, String number, UUID clientId, String clientName, String status, boolean allowPartial, String notes, int orders,
                          int tasksOpen, int tasksDone, int tasksShort, Instant createdAt, Instant releasedAt) {}
    public record OrderView(UUID orderId, String orderReference, String status, String shipToName, int lines, BigDecimal unitsOrdered) {}
    public record DemandView(UUID itemId, String sku, String description, BigDecimal qtyOrdered) {}
    public record Cluster(Summary summary, List<WhseClusterRules.Tote> totes, List<WhseClusterRules.ToteTotal> toteTotals, List<WhseClusterRules.Stop> stops) {}
    public record Detail(Summary summary, List<OrderView> orders, List<DemandView> demand, List<WhseWaveRules.PickLine> pickList) {}

    private void needActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_PICK_WAVE', ?, ?::jsonb)",
                tenant, actor, name, action, itemId, json);
    }

    private static String in(int n) { return String.join(",", java.util.Collections.nCopies(n, "?")); }

    private record OrderFacts(UUID id, UUID clientId, String reference, String status) {}

    /** Locks the chosen orders and checks they all exist, belong to the client, are pending and are in no other live wave. */
    private List<OrderFacts> checkOrders(UUID t, UUID clientId, List<UUID> ids, UUID exceptWave) {
        Object[] args = new Object[ids.size() + 1];
        args[0] = t;
        for (int i = 0; i < ids.size(); i++) args[i + 1] = ids.get(i);
        List<OrderFacts> found = jdbc.query("SELECT id, client_id, order_reference, status FROM whse_outbound_orders WHERE tenant_id = ? AND id IN (" + in(ids.size()) + ") FOR UPDATE",
                (rs, i) -> new OrderFacts(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)), args);
        List<OrderFacts> ordered = new ArrayList<>();
        for (UUID id : ids) {
            OrderFacts o = found.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Outbound order", id.toString()));
            if (!o.clientId().equals(clientId)) throw new IllegalArgumentException("Order " + (o.reference() == null ? "" : o.reference() + " ") + "belongs to a different client. A wave holds one client's orders.");
            WhseWaveRules.requirePending(o.reference(), o.status());
            List<String> other = exceptWave == null
                    ? jdbc.query("SELECT w.number FROM whse_pick_wave_orders x JOIN whse_pick_waves w ON w.id = x.wave_id WHERE x.tenant_id = ? AND x.order_id = ? AND x.live",
                            (rs, i) -> rs.getString(1), t, id)
                    : jdbc.query("SELECT w.number FROM whse_pick_wave_orders x JOIN whse_pick_waves w ON w.id = x.wave_id WHERE x.tenant_id = ? AND x.order_id = ? AND x.live AND x.wave_id <> ?",
                            (rs, i) -> rs.getString(1), t, id, exceptWave);
            if (!other.isEmpty()) throw new IllegalStateException("Order " + (o.reference() == null ? "" : o.reference() + " ") + "is already in wave " + other.get(0) + ".");
            ordered.add(o);
        }
        return ordered;
    }

    @Transactional
    public Detail create(TenantId tenantId, UUID clientId, List<UUID> orderIds, String notes, boolean allowPartial, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseWaveRules.checkOrders(orderIds);
        WhseWaveRules.checkNotes(notes);
        Integer client = jdbc.queryForObject("SELECT count(*) FROM whse_clients WHERE id = ? AND tenant_id = ?", Integer.class, clientId, t);
        if (client == null || client == 0) throw new ResourceNotFoundException("Client", String.valueOf(clientId));
        checkOrders(t, clientId, orderIds, null);
        UUID id = UUID.randomUUID();
        String number = WhseWaveRules.numberFor(sequences.nextValue(tenantId, SEQUENCE));
        jdbc.update("INSERT INTO whse_pick_waves (id, tenant_id, number, client_id, status, notes, allow_partial, created_by) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?)",
                id, t, number, clientId, notes == null || notes.isBlank() ? null : notes.strip(), allowPartial, actor);
        for (UUID o : orderIds) jdbc.update("INSERT INTO whse_pick_wave_orders (wave_id, tenant_id, order_id) VALUES (?, ?, ?)", id, t, o);
        audit(t, actor, "WHSE_WAVE_CREATED", id, "{\"number\":\"" + number + "\",\"orders\":" + orderIds.size() + "}");
        log.info("[Warehousing] WHSE_WAVE_CREATED tenant={} by={} wave={} orders={}", t, actor, number, orderIds.size());
        return get(tenantId, id);
    }

    private String lockStatus(UUID t, UUID waveId) {
        List<String> st = jdbc.query("SELECT status FROM whse_pick_waves WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), waveId, t);
        if (st.isEmpty()) throw new ResourceNotFoundException("Pick wave", waveId.toString());
        return st.get(0);
    }

    private int liveCount(UUID waveId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_pick_wave_orders WHERE wave_id = ? AND live", Integer.class, waveId);
        return n == null ? 0 : n;
    }

    /** Adds orders to a draft wave. */
    @Transactional
    public Detail addOrders(TenantId tenantId, UUID waveId, List<UUID> orderIds, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseWaveRules.requireDraft(lockStatus(t, waveId), "changed");
        WhseWaveRules.checkOrders(orderIds);
        UUID clientId = jdbc.queryForObject("SELECT client_id FROM whse_pick_waves WHERE id = ?", UUID.class, waveId);
        if (liveCount(waveId) + orderIds.size() > WhseWaveRules.MAX_ORDERS) throw new IllegalArgumentException("A wave can hold at most " + WhseWaveRules.MAX_ORDERS + " orders.");
        checkOrders(t, clientId, orderIds, waveId);
        for (UUID o : orderIds) {
            jdbc.update("INSERT INTO whse_pick_wave_orders (wave_id, tenant_id, order_id) VALUES (?, ?, ?) ON CONFLICT (wave_id, order_id) DO UPDATE SET live = TRUE, added_at = now()", waveId, t, o);
        }
        audit(t, actor, "WHSE_WAVE_ORDERS_ADDED", waveId, "{\"orders\":" + orderIds.size() + "}");
        return get(tenantId, waveId);
    }

    /** Takes one order out of a draft wave. The wave keeps at least one order; to drop them all, cancel it. */
    @Transactional
    public Detail removeOrder(TenantId tenantId, UUID waveId, UUID orderId, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseWaveRules.requireDraft(lockStatus(t, waveId), "changed");
        if (liveCount(waveId) <= 1) throw new IllegalStateException("A wave needs at least one order. Cancel the wave instead.");
        int n = jdbc.update("UPDATE whse_pick_wave_orders SET live = FALSE WHERE wave_id = ? AND tenant_id = ? AND order_id = ? AND live", waveId, t, orderId);
        if (n == 0) throw new ResourceNotFoundException("Order in wave", orderId.toString());
        audit(t, actor, "WHSE_WAVE_ORDER_REMOVED", waveId, "{\"order\":\"" + orderId + "\"}");
        return get(tenantId, waveId);
    }

    @Transactional
    public Detail cancel(TenantId tenantId, UUID waveId, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseWaveRules.requireDraft(lockStatus(t, waveId), "cancelled");
        jdbc.update("UPDATE whse_pick_waves SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = now() WHERE id = ? AND tenant_id = ?", actor, waveId, t);
        jdbc.update("UPDATE whse_pick_wave_orders SET live = FALSE WHERE wave_id = ? AND tenant_id = ?", waveId, t);
        audit(t, actor, "WHSE_WAVE_CANCELLED", waveId, "{}");
        return get(tenantId, waveId);
    }

    /** Starts picking for every order in the wave, in the order they were added. All or nothing. */
    @Transactional
    public Detail release(TenantId tenantId, UUID waveId, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        WhseWaveRules.requireDraft(lockStatus(t, waveId), "released");
        boolean partial = Boolean.TRUE.equals(jdbc.queryForObject("SELECT allow_partial FROM whse_pick_waves WHERE id = ?", Boolean.class, waveId));
        List<UUID> ids = jdbc.query("SELECT order_id FROM whse_pick_wave_orders WHERE wave_id = ? AND tenant_id = ? AND live ORDER BY added_at, order_id", (rs, i) -> rs.getObject(1, UUID.class), waveId, t);
        if (ids.isEmpty()) throw new IllegalStateException("This wave has no orders.");
        for (UUID id : ids) orders.startPicking(tenantId, id, actor, partial);
        jdbc.update("UPDATE whse_pick_waves SET status = 'RELEASED', released_by = ?, released_at = now() WHERE id = ? AND tenant_id = ?", actor, waveId, t);
        audit(t, actor, "WHSE_WAVE_RELEASED", waveId, "{\"orders\":" + ids.size() + ",\"allowPartial\":" + partial + "}");
        log.info("[Warehousing] WHSE_WAVE_RELEASED tenant={} by={} wave={} orders={}", t, actor, waveId, ids.size());
        return get(tenantId, waveId);
    }

    // ── reading ───────────────────────────────────────────────────────────

    private static final String SUMMARY_SQL = """
            SELECT w.id, w.number, w.client_id, c.trading_name, w.status, w.allow_partial, w.notes, w.created_at, w.released_at,
                   (SELECT count(*) FROM whse_pick_wave_orders x WHERE x.wave_id = w.id AND x.live),
                   (SELECT count(*) FROM whse_tasks k WHERE k.tenant_id = w.tenant_id AND k.task_type = 'PICK' AND k.status IN ('OPEN','IN_PROGRESS')
                       AND k.reference_id IN (SELECT x.order_id FROM whse_pick_wave_orders x WHERE x.wave_id = w.id AND x.live)),
                   (SELECT count(*) FROM whse_tasks k WHERE k.tenant_id = w.tenant_id AND k.task_type = 'PICK' AND k.status = 'DONE'
                       AND k.reference_id IN (SELECT x.order_id FROM whse_pick_wave_orders x WHERE x.wave_id = w.id AND x.live)),
                   (SELECT count(*) FROM whse_tasks k WHERE k.tenant_id = w.tenant_id AND k.task_type = 'PICK' AND k.status = 'SHORT'
                       AND k.reference_id IN (SELECT x.order_id FROM whse_pick_wave_orders x WHERE x.wave_id = w.id AND x.live))
              FROM whse_pick_waves w JOIN whse_clients c ON c.id = w.client_id
             WHERE w.tenant_id = ?""";

    private static Summary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Summary(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getBoolean(6), rs.getString(7),
                rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getInt(13), rs.getTimestamp(8).toInstant(), rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant());
    }

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId tenantId, String status) {
        String sql = SUMMARY_SQL + (status == null || status.isBlank() ? "" : " AND w.status = ?") + " ORDER BY w.created_at DESC LIMIT 200";
        Object[] args = status == null || status.isBlank() ? new Object[]{tenantId.getValue()} : new Object[]{tenantId.getValue(), status.trim().toUpperCase(java.util.Locale.ROOT)};
        return jdbc.query(sql, (rs, i) -> summary(rs), args);
    }

    @Transactional(readOnly = true)
    public Detail get(TenantId tenantId, UUID waveId) {
        UUID t = tenantId.getValue();
        List<Summary> s = jdbc.query(SUMMARY_SQL + " AND w.id = ?", (rs, i) -> summary(rs), t, waveId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Pick wave", waveId.toString());
        List<OrderView> os = jdbc.query("""
                SELECT o.id, o.order_reference, o.status, o.ship_to_name, (SELECT count(*) FROM whse_outbound_order_lines l WHERE l.order_id = o.id),
                       COALESCE((SELECT sum(l.qty_ordered) FROM whse_outbound_order_lines l WHERE l.order_id = o.id), 0)
                  FROM whse_pick_wave_orders x JOIN whse_outbound_orders o ON o.id = x.order_id
                 WHERE x.wave_id = ? AND x.tenant_id = ? AND x.live ORDER BY x.added_at, o.order_reference""",
                (rs, i) -> new OrderView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getBigDecimal(6)), waveId, t);
        List<DemandView> demand = jdbc.query("""
                SELECT i.id, i.sku, i.description, sum(l.qty_ordered)
                  FROM whse_pick_wave_orders x JOIN whse_outbound_order_lines l ON l.order_id = x.order_id JOIN whse_items i ON i.id = l.item_id
                 WHERE x.wave_id = ? AND x.tenant_id = ? AND x.live GROUP BY i.id, i.sku, i.description ORDER BY i.sku""",
                (rs, i) -> new DemandView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), waveId, t);
        List<WhseWaveRules.PickLine> pick = List.of();
        if ("RELEASED".equals(s.get(0).status())) {
            List<WhseWaveRules.Task> tasks = jdbc.query("""
                    SELECT k.id, k.reference_id, k.reference_number, k.item_id, i.sku, i.description, k.lot_id, lt.lot_number, k.from_location_id, loc.code,
                           k.pick_sequence, k.qty, k.qty_done, k.status
                      FROM whse_tasks k JOIN whse_items i ON i.id = k.item_id JOIN whse_locations loc ON loc.id = k.from_location_id LEFT JOIN whse_lots lt ON lt.id = k.lot_id
                     WHERE k.tenant_id = ? AND k.task_type = 'PICK'
                       AND k.reference_id IN (SELECT x.order_id FROM whse_pick_wave_orders x WHERE x.wave_id = ? AND x.live)""",
                    (rs, i) -> new WhseWaveRules.Task(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6),
                            rs.getObject(7, UUID.class), rs.getString(8), rs.getObject(9, UUID.class), rs.getString(10), (Integer) rs.getObject(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getString(14)),
                    t, waveId);
            pick = WhseWaveRules.combine(tasks);
        }
        return new Detail(s.get(0), os, demand, pick);
    }

    /** The released wave's pick list laid out for cluster picking: one walk, one tote per order. A guide only; picks are still confirmed per order. */
    @Transactional(readOnly = true)
    public Cluster cluster(TenantId tenantId, UUID waveId) {
        Detail d = get(tenantId, waveId);
        WhseClusterRules.requireReleased(d.summary().status());
        List<WhseClusterRules.Tote> totes = WhseClusterRules.assignTotes(d.orders().stream().map(o -> new WhseClusterRules.OrderRef(o.orderId(), o.orderReference())).toList());
        List<WhseClusterRules.Stop> stops = WhseClusterRules.stops(d.pickList(), totes);
        return new Cluster(d.summary(), totes, WhseClusterRules.totals(totes, stops), stops);
    }
}
