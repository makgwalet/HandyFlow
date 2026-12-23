package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Activity billing, part 2: turns the day's events into charges for clients whose switch is on. Run by the nightly accrual job (and the
 * back-fill) right after storage accrual. It only writes new charge rows; a charge already written is never touched, so running a day
 * twice writes nothing the second time (the database also refuses a second charge for the same source event).
 *
 * What counts as an event on a day D:
 * <ul>
 *   <li>RECEIPT: an inbound shipment that is fully received, with received date D. One per shipment.</li>
 *   <li>PALLET_RECEIVED: the pallets recorded on that shipment, when more than none. Charged once; recording pallets later does not add a charge for a day already done.</li>
 *   <li>ORDER: an outbound order that is shipped, with shipped date D. One per order.</li>
 *   <li>ORDER_LINE: the lines of that order with something picked. UNIT_PICKED: the units picked on it. CARTON_PACKED: its packages.</li>
 * </ul>
 * A client with no price in force on D for an event is not charged for it, and cannot be charged for it later (a price never starts in the past).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseActivityAccrualService {

    private final JdbcTemplate jdbc;

    /** @return number of charge rows written for the day */
    @Transactional
    public int accrueForTenant(UUID tenantId, LocalDate date) {
        Set<UUID> enabled = new HashSet<>(jdbc.query("SELECT id FROM whse_clients WHERE tenant_id = ? AND activity_billing",
                (rs, i) -> rs.getObject(1, UUID.class), tenantId));
        if (enabled.isEmpty()) return 0;

        Map<UUID, List<WhseActivityRules.Rate>> rates = new HashMap<>();
        jdbc.query("SELECT id, client_id, event_type, unit_price, effective_from FROM whse_activity_rates WHERE tenant_id = ?", rs -> {
            rates.computeIfAbsent(rs.getObject("client_id", UUID.class), k -> new ArrayList<>()).add(new WhseActivityRules.Rate(
                    rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getBigDecimal("unit_price"), rs.getDate("effective_from").toLocalDate()));
        }, tenantId);

        List<WhseActivityRules.Event> events = new ArrayList<>();
        jdbc.query("SELECT id, client_id, pallets_received FROM whse_inbound_shipments WHERE tenant_id = ? AND status = 'RECEIVED' AND received_date = ?", rs -> {
            UUID client = rs.getObject("client_id", UUID.class);
            if (!enabled.contains(client)) return;
            UUID shipment = rs.getObject("id", UUID.class);
            events.add(new WhseActivityRules.Event("RECEIPT", "INBOUND_SHIPMENT", shipment, client, date, BigDecimal.ONE));
            int pallets = rs.getInt("pallets_received");
            if (!rs.wasNull() && pallets > 0) events.add(new WhseActivityRules.Event("PALLET_RECEIVED", "INBOUND_SHIPMENT", shipment, client, date, BigDecimal.valueOf(pallets)));
        }, tenantId, java.sql.Date.valueOf(date));
        jdbc.query("""
                SELECT o.id, o.client_id,
                       (SELECT count(*) FROM whse_outbound_order_lines l WHERE l.tenant_id = o.tenant_id AND l.order_id = o.id AND l.qty_picked > 0) AS lines,
                       (SELECT COALESCE(sum(l.qty_picked), 0) FROM whse_outbound_order_lines l WHERE l.tenant_id = o.tenant_id AND l.order_id = o.id AND l.qty_picked > 0) AS units,
                       (SELECT count(*) FROM whse_packages p WHERE p.tenant_id = o.tenant_id AND p.order_id = o.id) AS cartons
                  FROM whse_outbound_orders o WHERE o.tenant_id = ? AND o.status = 'SHIPPED' AND o.shipped_date = ?""", rs -> {
            UUID client = rs.getObject("client_id", UUID.class);
            if (!enabled.contains(client)) return;
            UUID order = rs.getObject("id", UUID.class);
            events.add(new WhseActivityRules.Event("ORDER", "OUTBOUND_ORDER", order, client, date, BigDecimal.ONE));
            events.add(new WhseActivityRules.Event("ORDER_LINE", "OUTBOUND_ORDER", order, client, date, rs.getBigDecimal("lines")));
            events.add(new WhseActivityRules.Event("UNIT_PICKED", "OUTBOUND_ORDER", order, client, date, rs.getBigDecimal("units")));
            events.add(new WhseActivityRules.Event("CARTON_PACKED", "OUTBOUND_ORDER", order, client, date, rs.getBigDecimal("cartons")));
        }, tenantId, java.sql.Date.valueOf(date));

        int written = 0;
        for (WhseActivityRules.NewCharge c : WhseActivityRules.plan(events, rates)) {
            WhseActivityRules.Event e = c.event();
            written += jdbc.update("""
                    INSERT INTO whse_activity_accruals (id, tenant_id, client_id, event_type, event_date, source_type, source_id, quantity, unit_price, amount, rate_id)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (tenant_id, event_type, source_type, source_id) DO NOTHING""",
                    UUID.randomUUID(), tenantId, e.clientId(), e.eventType(), e.date(), e.sourceType(), e.sourceId(),
                    e.quantity(), c.rate().unitPrice(), c.amount(), c.rate().id());
        }
        if (written > 0) log.info("[Warehousing] Activity accrual tenant={} date={} written={}", tenantId, date, written);
        return written;
    }
}
