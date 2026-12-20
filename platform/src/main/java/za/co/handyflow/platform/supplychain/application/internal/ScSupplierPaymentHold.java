package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.ap.application.SupplierPaymentHoldPort;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SC-3: Supply Chain's answer to AP. Suppliers are matched by name (AP keeps its banking by name). A supplier that Supply Chain
 * does not know is not held, so AP-only suppliers pay as before.
 */
@Component
@RequiredArgsConstructor
public class ScSupplierPaymentHold implements SupplierPaymentHoldPort {

    private final JdbcTemplate jdbc;
    private final SupplierBankChangeService bankChanges;

    @Override
    public Map<String, String> held(TenantId tenantId, Map<String, String> accountBySupplierName) {
        Map<String, String> out = new LinkedHashMap<>();
        if (accountBySupplierName == null) return out;
        for (Map.Entry<String, String> e : accountBySupplierName.entrySet()) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, bank_account FROM sc_suppliers WHERE tenant_id = ? AND lower(name) = lower(?) AND deleted_at IS NULL",
                    tenantId.getValue(), e.getKey());
            for (Map<String, Object> r : rows) {
                boolean pending = bankChanges.hasPendingChange(tenantId, (UUID) r.get("id"));
                String why = ScPaymentHoldRules.problem(pending, (String) r.get("bank_account"), e.getValue());
                if (why != null) { out.put(e.getKey(), why); break; }
            }
        }
        return out;
    }
}
