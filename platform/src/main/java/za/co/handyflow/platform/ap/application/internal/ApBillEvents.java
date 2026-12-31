package za.co.handyflow.platform.ap.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.ap.dto.BillEventResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What people did to a bill. Rows are only added; the database refuses anything else (V1557). */
@Component
@RequiredArgsConstructor
public class ApBillEvents {

    static final String EDITED = "EDITED", PROJECT = "PROJECT", FIRST_APPROVAL = "FIRST_APPROVAL", APPROVED = "APPROVED", REJECTED = "REJECTED",
            CANCEL_ASKED = "CANCEL_ASKED", KEPT = "KEPT", CANCELLED = "CANCELLED";

    /** Whoever changes one of these decides what is paid, to whom or when. */
    private static final Set<String> MONEY = Set.of("amount", "vatAmount", "supplierName", "billDate", "dueDate");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;

    void add(TenantId tenantId, UUID billId, String event, UUID actor, String reason) { add(tenantId, billId, event, actor, reason, Map.of()); }

    void add(TenantId tenantId, UUID billId, String event, UUID actor, String reason, Map<String, List<String>> changes) {
        try {
            jdbc.update("INSERT INTO ap_bill_events (tenant_id, bill_id, event, changes, money_changed, reason, actor_id) VALUES (?, ?, ?, ?::jsonb, ?, ?, ?)",
                    tenantId.getValue(), billId, event, changes.isEmpty() ? null : JSON.writeValueAsString(changes), changes.keySet().stream().anyMatch(MONEY::contains),
                    reason != null && reason.length() > 500 ? reason.substring(0, 500) : reason, actor);
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    /** Who changed the amount, supplier or dates, each once, the last change last. */
    List<UUID> moneyChangedBy(TenantId tenantId, UUID billId) {
        return jdbc.queryForList("SELECT actor_id FROM ap_bill_events WHERE tenant_id = ? AND bill_id = ? AND money_changed AND actor_id IS NOT NULL GROUP BY actor_id ORDER BY max(at)",
                UUID.class, tenantId.getValue(), billId);
    }

    List<BillEventResponse> of(TenantId tenantId, UUID billId) {
        return jdbc.query("SELECT e.event, e.changes::text AS changes, e.reason, e.at, trim(concat_ws(' ', u.first_name, u.last_name)) AS name "
                        + "FROM ap_bill_events e LEFT JOIN users u ON u.id = e.actor_id AND u.tenant_id = e.tenant_id WHERE e.tenant_id = ? AND e.bill_id = ? ORDER BY e.at DESC",
                (rs, n) -> new BillEventResponse(rs.getString("event"), rs.getString("name"), read(rs.getString("changes")), rs.getString("reason"), at(rs.getTimestamp("at"))),
                tenantId.getValue(), billId);
    }

    private static java.time.Instant at(Timestamp t) { return t.toInstant(); }

    private static Map<String, List<String>> read(String json) {
        if (json == null) return Map.of();
        try { return JSON.readValue(json, new TypeReference<>() {}); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
