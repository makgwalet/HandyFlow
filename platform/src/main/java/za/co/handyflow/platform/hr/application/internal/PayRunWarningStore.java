package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The points to check from a pay run's last calculation, kept so that reopening the run shows them again. Each calculation replaces the list. */
@Component
@RequiredArgsConstructor
public class PayRunWarningStore {

    private final JdbcTemplate jdbc;

    @Transactional
    public void replace(TenantId tenantId, UUID runId, List<String> warnings) {
        jdbc.update("DELETE FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ?", tenantId.getValue(), runId);
        int i = 0;
        for (String w : warnings) {
            jdbc.update("INSERT INTO hr_pay_run_warnings (tenant_id, pay_run_id, position, message) VALUES (?, ?, ?, ?)", tenantId.getValue(), runId, i++, w);
        }
    }

    @Transactional(readOnly = true)
    public List<String> list(TenantId tenantId, UUID runId) {
        return jdbc.queryForList("SELECT message FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ? ORDER BY position",
                String.class, tenantId.getValue(), runId);
    }
}
