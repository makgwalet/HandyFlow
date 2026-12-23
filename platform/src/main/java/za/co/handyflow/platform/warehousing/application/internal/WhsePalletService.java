package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * The number of pallets that arrived on an inbound shipment. It only records the count; a charge is written by the nightly accrual job
 * when the client's activity billing is on and a PALLET_RECEIVED price is in force. Every change is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhsePalletService {

    private final JdbcTemplate jdbc;

    public record Pallets(UUID shipmentId, Integer palletsReceived, boolean charged) {}

    @Transactional(readOnly = true)
    public Pallets get(TenantId tenantId, UUID shipmentId) {
        List<Integer[]> r = jdbc.query("SELECT pallets_received FROM whse_inbound_shipments WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Integer[]{(Integer) rs.getObject(1)}, shipmentId, tenantId.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Inbound shipment", shipmentId.toString());
        return new Pallets(shipmentId, r.get(0)[0], charged(tenantId, shipmentId));
    }

    @Transactional
    public Pallets set(TenantId tenantId, UUID shipmentId, Integer pallets, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        WhsePalletRules.checkCount(pallets);
        List<String> status = jdbc.query("SELECT status FROM whse_inbound_shipments WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> rs.getString(1), shipmentId, tenantId.getValue());
        if (status.isEmpty()) throw new ResourceNotFoundException("Inbound shipment", shipmentId.toString());
        WhsePalletRules.checkChangeAllowed(status.get(0), charged(tenantId, shipmentId));
        Integer before = jdbc.queryForObject("SELECT pallets_received FROM whse_inbound_shipments WHERE id = ? AND tenant_id = ?", Integer.class, shipmentId, tenantId.getValue());
        jdbc.update("UPDATE whse_inbound_shipments SET pallets_received = ?, pallets_recorded_by = ?, pallets_recorded_at = now() WHERE id = ? AND tenant_id = ?",
                pallets, actor, shipmentId, tenantId.getValue());
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, 'WHSE_PALLETS_RECORDED', 'WHSE_INBOUND_SHIPMENT', ?, ?::jsonb)",
                tenantId.getValue(), actor, name, shipmentId, "{\"before\":" + (before == null ? "null" : before.toString()) + ",\"after\":" + pallets + "}");
        log.info("[Warehousing] WHSE_PALLETS_RECORDED tenant={} by={} shipment={}", tenantId.getValue(), actor, shipmentId);
        return new Pallets(shipmentId, pallets, false);
    }

    private boolean charged(TenantId tenantId, UUID shipmentId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM whse_activity_accruals WHERE tenant_id = ? AND event_type = 'PALLET_RECEIVED' AND source_type = 'INBOUND_SHIPMENT' AND source_id = ?",
                Integer.class, tenantId.getValue(), shipmentId);
        return n != null && n > 0;
    }
}
