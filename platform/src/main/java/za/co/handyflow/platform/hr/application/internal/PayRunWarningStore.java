package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import za.co.handyflow.platform.hr.domain.model.PayRunPointRules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The points to check from a pay run's last calculation, kept so that reopening the run shows them again. Each calculation replaces the list. */
@Component
@RequiredArgsConstructor
public class PayRunWarningStore {

    private final JdbcTemplate jdbc;

    public void replace(TenantId tenantId, UUID runId, List<String> warnings) { replace(tenantId, runId, warnings, Map.of()); }

    /** {@code labels} maps "Name (number)" to the person, so each point is kept with whom it is about (points about the run have none). */
    @Transactional
    public void replace(TenantId tenantId, UUID runId, List<String> warnings, Map<String, UUID> labels) {
        jdbc.update("DELETE FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ?", tenantId.getValue(), runId);
        int i = 0;
        for (String w : warnings) {
            jdbc.update("INSERT INTO hr_pay_run_warnings (tenant_id, pay_run_id, position, message, employee_id) VALUES (?, ?, ?, ?, ?)",
                    tenantId.getValue(), runId, i++, w, PayRunPointRules.employeeFor(w, labels));
        }
    }

    /** The points about people, in the order they were made, without the person's label. */
    @Transactional(readOnly = true)
    public Map<UUID, List<String>> listByPerson(TenantId tenantId, UUID runId) {
        Map<UUID, List<String>> out = new LinkedHashMap<>();
        jdbc.query("SELECT employee_id, message FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ? AND employee_id IS NOT NULL ORDER BY position",
                rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(PayRunPointRules.withoutLabel(rs.getString(2))); },
                tenantId.getValue(), runId);
        return out;
    }

    @Transactional(readOnly = true)
    public List<String> list(TenantId tenantId, UUID runId) {
        return jdbc.queryForList("SELECT message FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ? ORDER BY position",
                String.class, tenantId.getValue(), runId);
    }
}
