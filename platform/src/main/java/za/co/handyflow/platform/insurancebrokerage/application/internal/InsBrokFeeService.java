package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client fees: a record of fees the brokerage charges clients. Record only. No invoice is raised, nothing is posted to the ledger, commission
 * is untouched and no price is supplied: fee type names are the company's own and the amount is typed by staff. A fee can be edited only while
 * it is charged; paying or waiving it is final. Adviser access applies through the client. The history keeps the amount and the new status,
 * never the reference, note or reason.
 */
@Service
@RequiredArgsConstructor
public class InsBrokFeeService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT f.id, f.client_id AS \"clientId\", c.client_name AS \"clientName\", f.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", "
                + "f.fee_type_name AS \"feeTypeName\", f.amount, f.charged_on AS \"chargedOn\", f.reference, f.note, f.status, f.paid_on AS \"paidOn\", f.waive_reason AS \"waiveReason\" "
                + "FROM insbrok_client_fees f JOIN insbrok_clients c ON c.id = f.client_id AND c.tenant_id = f.tenant_id "
                + "LEFT JOIN insbrok_policies p ON p.id = f.policy_id AND p.tenant_id = f.tenant_id WHERE f.tenant_id = ? ";
        if (status != null && !status.isBlank()) { sql += "AND f.status = ? "; args.add(status); }
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        return jdbc.queryForList(sql + "ORDER BY f.charged_on DESC, f.created_at DESC LIMIT 500", args.toArray());
    }

    /** The client's policies, to pick one for a fee. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> clientPolicies(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        return jdbc.queryForList("SELECT id, policy_number AS \"policyNumber\" FROM insbrok_policies WHERE tenant_id = ? AND client_id = ? AND status <> 'QUOTE' ORDER BY policy_number LIMIT 200",
                tenantId.getValue(), clientId);
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID clientId, UUID policyId, UUID feeTypeId, BigDecimal amount, LocalDate chargedOn, String reference, String note, UUID userId) {
        InsBrokRules.requireFee(amount, chargedOn, reference, note, LocalDate.now());
        access.requireClient(tenantId, clientId);
        List<String> names = jdbc.queryForList("SELECT name FROM insbrok_client_labels WHERE tenant_id = ? AND id = ? AND kind = 'FEE_TYPE' AND active", String.class, tenantId.getValue(), feeTypeId);
        if (names.isEmpty()) throw new IllegalArgumentException("Choose a fee type your company has set up");
        if (policyId != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_policies WHERE tenant_id = ? AND id = ? AND client_id = ?", Integer.class, tenantId.getValue(), policyId, clientId);
            if (n == null || n == 0) throw new IllegalArgumentException("That policy does not belong to this client");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_client_fees (id, tenant_id, client_id, policy_id, fee_type_id, fee_type_name, amount, charged_on, reference, note, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, policyId, feeTypeId, names.get(0), amount, Date.valueOf(chargedOn), blankToNull(reference), blankToNull(note), userId);
        history.record(tenantId, "CLIENT", clientId, "FEE_RECORDED", "Fee recorded: " + amount.toPlainString());
        return id;
    }

    /** Edits the amount, date, reference and note of a fee that is still charged. The client, policy and type stay as they were. */
    @Transactional
    public void update(TenantId tenantId, UUID id, BigDecimal amount, LocalDate chargedOn, String reference, String note) {
        Map<String, Object> f = require(tenantId, id);
        if (!"CHARGED".equals(String.valueOf(f.get("status")))) throw new IllegalStateException("A paid or waived fee cannot be edited");
        InsBrokRules.requireFee(amount, chargedOn, reference, note, LocalDate.now());
        jdbc.update("UPDATE insbrok_client_fees SET amount = ?, charged_on = ?, reference = ?, note = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'CHARGED'",
                amount, Date.valueOf(chargedOn), blankToNull(reference), blankToNull(note), tenantId.getValue(), id);
        history.record(tenantId, "CLIENT", (UUID) f.get("client_id"), "FEE_EDITED", "Fee changed: " + amount.toPlainString());
    }

    /** Marks a charged fee as paid or waived. Final; nothing is invoiced or posted. */
    @Transactional
    public void move(TenantId tenantId, UUID id, String status, LocalDate paidOn, String reason) {
        Map<String, Object> f = require(tenantId, id);
        String from = String.valueOf(f.get("status"));
        LocalDate charged = ((Date) f.get("charged_on")).toLocalDate();
        InsBrokRules.requireFeeMove(from, status, charged, paidOn, reason, LocalDate.now());
        jdbc.update("UPDATE insbrok_client_fees SET status = ?, paid_on = ?, waive_reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, "PAID".equals(status) ? Date.valueOf(paidOn) : null, "WAIVED".equals(status) ? reason.trim() : null, tenantId.getValue(), id, from);
        history.record(tenantId, "CLIENT", (UUID) f.get("client_id"), "FEE_" + status, "Fee " + status.toLowerCase());
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status, charged_on FROM insbrok_client_fees WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokClientFee", id.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        return rows.get(0);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
